package com.irtrackstudio.client.map;

import cam72cam.immersiverailroading.items.nbt.RailSettings;
import cam72cam.immersiverailroading.library.Gauge;
import cam72cam.immersiverailroading.library.SwitchState;
import cam72cam.immersiverailroading.library.TrackDirection;
import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.library.TrackPositionType;
import cam72cam.immersiverailroading.library.TrackSmoothing;
import cam72cam.immersiverailroading.registry.DefinitionManager;
import cam72cam.immersiverailroading.registry.TrackDefinition;
import cam72cam.immersiverailroading.render.rail.RailRender;
import cam72cam.immersiverailroading.track.TrackBase;
import cam72cam.immersiverailroading.util.IRFuzzy;
import cam72cam.immersiverailroading.util.PlacementInfo;
import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.mod.MinecraftClient;
import cam72cam.mod.entity.Player;
import cam72cam.mod.item.ItemStack;
import cam72cam.mod.math.Vec3d;
import cam72cam.mod.math.Vec3i;
import cam72cam.mod.render.StandardModel;
import cam72cam.mod.render.opengl.RenderContext;
import cam72cam.mod.render.opengl.RenderState;
import com.irtrackstudio.graph.GraphCompiler;
import com.irtrackstudio.graph.TrackGraphSession;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import util.Matrix4;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CAD-style modal picker for Immersive Railroading Track Settings:
 * - Track Type / Model (DefinitionManager.getTracks())
 * - Rail Bed & Rail Bed Fill (IRFuzzy.IR_RAIL_BED + real block icons)
 * - Gauge, Grade Crossing, Position Type, Smoothing
 * Accessible via [Style] / [B] in the 2D Track Studio.
 */
public class TrackSettingsScreen extends Screen {
    private enum Category {
        TRACK,
        RAIL_BED,
        BED_FILL,
        GAUGE
    }

    private static final int PANEL_W = 472;
    private static final int PANEL_H = 296;
    private static final int LEFT_COL_W = 174;
    private static final int ROW_H = 20;

    private final Screen parentScreen;
    private Category activeCategory = Category.TRACK;

    private final List<TrackDefinition> allTracks = new ArrayList<>();
    private final List<Gauge> allGauges = new ArrayList<>();
    private final List<ItemStack> allBeds = new ArrayList<>();

    private int panelX, panelY;
    private int listX, listY, listW, listH;
    private int prevX, prevY, prevW, prevH;
    private int scrollOffset = 0;
    private String searchQuery = "";
    private String toastText = null;
    private long toastExpireMs = 0L;

    private double previewYaw = 35.0;
    private double previewPitch = 58.0;
    private double previewZoom = 1.0;
    private boolean draggingPreview = false;
    private double dragLastX, dragLastY;
    private long lastRenderMs = 0L;
    private String cachedFillKey = null;
    private StandardModel cachedFillModel = null;

    private Button tabTrackBtn;
    private Button tabBedBtn;
    private Button tabFillBtn;
    private Button tabGaugeBtn;
    private Button crossingBtn;
    private Button posTypeBtn;
    private Button smoothingBtn;
    private EditBox searchBox;

    public TrackSettingsScreen(Screen parentScreen) {
        super(Component.literal("IR Track Studio — Track Style & Ballast"));
        this.parentScreen = parentScreen;
        loadRegistries();
    }

    private void loadRegistries() {
        allTracks.clear();
        allGauges.clear();
        allBeds.clear();

        List<TrackDefinition> defs = DefinitionManager.getTracks();
        if (defs != null) {
            Set<String> seenTracks = new HashSet<>();
            for (TrackDefinition d : defs) {
                if (d == null || d.trackID == null) {
                    continue;
                }
                if (seenTracks.add(d.trackID)) {
                    allTracks.add(d);
                }
            }
        }

        List<Gauge> gauges = Gauge.values();
        if (gauges != null) {
            Set<Long> seenGaugeVals = new HashSet<>();
            Set<String> seenGaugeNames = new HashSet<>();
            for (Gauge g : gauges) {
                if (g == null) {
                    continue;
                }
                long key = Math.round(g.value() * 10000.0);
                if (seenGaugeVals.add(key) && seenGaugeNames.add(g.toString())) {
                    allGauges.add(g);
                }
            }
        }

        allBeds.add(ItemStack.EMPTY);
        List<ItemStack> nonEmptyBeds = new ArrayList<>();
        List<ItemStack> enumerated = IRFuzzy.IR_RAIL_BED.enumerate();
        if (enumerated != null) {
            Set<Item> seenItems = new HashSet<>();
            Set<String> seenNames = new HashSet<>();
            for (ItemStack candidate : enumerated) {
                if (candidate == null || candidate.isEmpty()) {
                    continue;
                }
                Item item = candidate.internal().getItem();
                String normName = candidate.getDisplayName().trim().toLowerCase(Locale.ROOT);
                if (!seenItems.add(item) || !seenNames.add(normName)) {
                    continue;
                }
                ItemStack single = candidate.copy();
                single.internal().setCount(1);
                nonEmptyBeds.add(single);
            }
        }
        nonEmptyBeds.sort(Comparator.comparing(st -> st.getDisplayName().toLowerCase(Locale.ROOT)));
        allBeds.addAll(nonEmptyBeds);
    }

    private void showToast(String msg) {
        this.toastText = msg;
        this.toastExpireMs = System.currentTimeMillis() + 2500L;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        // Rendered directly over the live Track Studio editor in render() so super.render() doesn't re-dim the panel.
    }

    @Override
    protected void init() {
        super.init();
        StudioGuiScale.applyForScreen(this);
        if (parentScreen != null && (parentScreen.width != this.width || parentScreen.height != this.height)) {
            parentScreen.resize(Minecraft.getInstance(), this.width, this.height);
        }
        panelX = (this.width - PANEL_W) / 2;
        panelY = (this.height - PANEL_H) / 2;

        int lx = panelX + 10;
        int ly = panelY + 38;
        int bh = 19;

        tabTrackBtn = Button.builder(Component.literal("Track Type"), b -> setCategory(Category.TRACK))
                .bounds(lx, ly, LEFT_COL_W, bh).build();
        addRenderableWidget(tabTrackBtn);
        ly += 21;

        tabBedBtn = Button.builder(Component.literal("Rail Bed"), b -> setCategory(Category.RAIL_BED))
                .bounds(lx, ly, LEFT_COL_W, bh).build();
        addRenderableWidget(tabBedBtn);
        ly += 21;

        tabFillBtn = Button.builder(Component.literal("Bed Fill"), b -> setCategory(Category.BED_FILL))
                .bounds(lx, ly, LEFT_COL_W, bh).build();
        addRenderableWidget(tabFillBtn);
        ly += 21;

        tabGaugeBtn = Button.builder(Component.literal("Gauge"), b -> setCategory(Category.GAUGE))
                .bounds(lx, ly, LEFT_COL_W, bh).build();
        addRenderableWidget(tabGaugeBtn);

        ly = panelY + 142;

        crossingBtn = Button.builder(Component.literal(""), b -> {
            TrackGraphSession s = TrackGraphSession.get();
            RailSettings cur = s.getBaseSettings();
            s.setBaseSettings(cur.with(m -> m.isGradeCrossing = !cur.isGradeCrossing));
            syncLabels();
        }).bounds(lx, ly, LEFT_COL_W, 18).build();
        addRenderableWidget(crossingBtn);
        ly += 20;

        posTypeBtn = Button.builder(Component.literal(""), b -> {
            TrackGraphSession s = TrackGraphSession.get();
            RailSettings cur = s.getBaseSettings();
            TrackPositionType[] vals = TrackPositionType.values();
            TrackPositionType next = vals[(cur.posType.ordinal() + 1) % vals.length];
            s.setBaseSettings(cur.with(m -> m.posType = next));
            syncLabels();
        }).bounds(lx, ly, LEFT_COL_W, 18).build();
        addRenderableWidget(posTypeBtn);
        ly += 20;

        smoothingBtn = Button.builder(Component.literal(""), b -> {
            TrackGraphSession s = TrackGraphSession.get();
            RailSettings cur = s.getBaseSettings();
            TrackSmoothing[] vals = TrackSmoothing.values();
            TrackSmoothing next = vals[(cur.smoothing.ordinal() + 1) % vals.length];
            s.setBaseSettings(cur.with(m -> m.smoothing = next));
            syncLabels();
        }).bounds(lx, ly, LEFT_COL_W, 18).build();
        addRenderableWidget(smoothingBtn);
        ly += 20;

        addRenderableWidget(Button.builder(Component.literal("Copy Offhand"), b -> copyFromOffhand())
                .bounds(lx, ly, LEFT_COL_W, 18).build());

        int by = panelY + PANEL_H - 27;
        addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
            TrackGraphSession.get().setBaseSettings(GraphCompiler.defaultSettings());
            syncLabels();
            showToast("Reset to default IR settings");
        }).bounds(lx, by, 72, 19).build());

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(lx + 76, by, LEFT_COL_W - 76, 19).build());

        // Right column: search box + scrollable list viewport
        listX = panelX + LEFT_COL_W + 22;
        listW = PANEL_W - LEFT_COL_W - 32;
        searchBox = new EditBox(this.font, listX, panelY + 28, listW, 18, Component.literal("Search"));
        searchBox.setHint(Component.literal("Search..."));
        searchBox.setMaxLength(48);
        searchBox.setValue(searchQuery);
        searchBox.setResponder(text -> {
            searchQuery = text != null ? text : "";
            scrollOffset = 0;
        });
        addRenderableWidget(searchBox);

        listY = panelY + 50;
        listH = 128;

        prevX = listX;
        prevY = listY + listH + 8;
        prevW = listW;
        prevH = (panelY + PANEL_H - 8) - prevY;

        syncLabels();
    }

    private void setCategory(Category cat) {
        this.activeCategory = cat;
        this.scrollOffset = 0;
        syncLabels();
    }

    private void copyFromOffhand() {
        Player p = MinecraftClient.getPlayer();
        if (p == null) {
            return;
        }
        ItemStack offhand = p.getHeldItem(Player.Hand.SECONDARY);
        if (offhand == null || offhand.isEmpty()) {
            showToast("Offhand is empty");
            return;
        }
        String itemDesc = offhand.internal().getItem().getDescriptionId();
        TrackGraphSession session = TrackGraphSession.get();
        if (itemDesc.contains("immersiverailroading") && itemDesc.contains("track")) {
            RailSettings imported = RailSettings.from(offhand);
            if (imported != null) {
                session.setBaseSettings(imported);
                syncLabels();
                showToast("Imported settings from IR Blueprint");
                return;
            }
        }
        if (offhand.internal().getItem() instanceof BlockItem) {
            RailSettings cur = session.getBaseSettings();
            ItemStack single = offhand.copy();
            single.internal().setCount(1);
            if (activeCategory == Category.BED_FILL) {
                session.setBaseSettings(cur.with(m -> m.railBedFill = single));
                showToast("Bed Fill: " + single.getDisplayName());
            } else {
                session.setBaseSettings(cur.with(m -> m.railBed = single));
                showToast("Rail Bed: " + single.getDisplayName());
            }
            syncLabels();
            return;
        }
        showToast("Hold an IR Blueprint or block in offhand");
    }

    private void syncLabels() {
        RailSettings s = TrackGraphSession.get().getBaseSettings();
        if (tabTrackBtn != null) {
            tabTrackBtn.setMessage(Component.literal((activeCategory == Category.TRACK ? "▸ " : "") + "Track: " + shortName(resolveTrackName(s.track), 16)));
        }
        if (tabBedBtn != null) {
            String name = (s.railBed == null || s.railBed.isEmpty()) ? "None" : s.railBed.getDisplayName();
            tabBedBtn.setMessage(Component.literal((activeCategory == Category.RAIL_BED ? "▸ " : "") + "Bed: " + shortName(name, 16)));
        }
        if (tabFillBtn != null) {
            String name = (s.railBedFill == null || s.railBedFill.isEmpty()) ? "None" : s.railBedFill.getDisplayName();
            tabFillBtn.setMessage(Component.literal((activeCategory == Category.BED_FILL ? "▸ " : "") + "Fill: " + shortName(name, 16)));
        }
        if (tabGaugeBtn != null) {
            tabGaugeBtn.setMessage(Component.literal((activeCategory == Category.GAUGE ? "▸ " : "") + "Gauge: " + shortName(s.gauge.toString(), 15)));
        }
        if (crossingBtn != null) {
            crossingBtn.setMessage(Component.literal("Grade Crossing: " + (s.isGradeCrossing ? "ON" : "OFF")));
        }
        if (posTypeBtn != null) {
            posTypeBtn.setMessage(Component.literal("Pos: " + s.posType.name()));
        }
        if (smoothingBtn != null) {
            smoothingBtn.setMessage(Component.literal("Smooth: " + s.smoothing.name()));
        }
    }

    private String resolveTrackName(String trackId) {
        if (trackId == null || trackId.isEmpty()) {
            return "default";
        }
        for (TrackDefinition d : allTracks) {
            if (trackId.equals(d.trackID)) {
                return (d.name != null && !d.name.isEmpty()) ? d.name : d.trackID;
            }
        }
        return trackId;
    }

    private static String shortName(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private List<Object> getFilteredItems() {
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<Object> out = new ArrayList<>();
        switch (activeCategory) {
            case TRACK -> {
                for (TrackDefinition d : allTracks) {
                    String name = (d.name != null && !d.name.isEmpty()) ? d.name : d.trackID;
                    String pack = d.packName != null ? d.packName : "";
                    if (q.isEmpty()
                            || name.toLowerCase(Locale.ROOT).contains(q)
                            || d.trackID.toLowerCase(Locale.ROOT).contains(q)
                            || pack.toLowerCase(Locale.ROOT).contains(q)) {
                        out.add(d);
                    }
                }
            }
            case RAIL_BED, BED_FILL -> {
                for (ItemStack st : allBeds) {
                    String name = st.isEmpty() ? "None" : st.getDisplayName();
                    if (q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q)) {
                        out.add(st);
                    }
                }
            }
            case GAUGE -> {
                for (Gauge g : allGauges) {
                    String lbl = g.toString() + " " + String.format("%.3fm", g.value());
                    if (q.isEmpty() || lbl.toLowerCase(Locale.ROOT).contains(q)) {
                        out.add(g);
                    }
                }
            }
        }
        return out;
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        if (parentScreen != null) {
            parentScreen.render(gg, -1000, -1000, partialTick);
            gg.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
        gg.fill(0, 0, this.width, this.height, 0x99080B10);

        // Uniform sectioned Minecraft panel matching Presets popover
        TrackMapScreen.drawMcPanel(gg, panelX, panelY, PANEL_W, PANEL_H);
        gg.drawString(this.font, "TRACK STYLE & BALLAST", panelX + 10, panelY + 9, 0xFF55FFFF, false);

        if (toastText != null && System.currentTimeMillis() < toastExpireMs) {
            int tw = this.font.width(toastText);
            gg.drawString(this.font, toastText, panelX + PANEL_W - tw - 10, panelY + 9, 0xFF66FFAA, false);
        } else {
            String catTitle = switch (activeCategory) {
                case TRACK -> "Select Track Model";
                case RAIL_BED -> "Select Rail Bed";
                case BED_FILL -> "Select Bed Fill";
                case GAUGE -> "Select Track Gauge";
            };
            int tw = this.font.width(catTitle);
            gg.drawString(this.font, catTitle, panelX + PANEL_W - tw - 10, panelY + 9, 0xFFD0D8E0, false);
        }
        TrackMapScreen.drawMcDividerH(gg, panelX + 8, panelY + 21, panelX + PANEL_W - 8);

        // Left column section headers & divider matching Presets
        int lx = panelX + 10;
        gg.drawString(this.font, "CATEGORY", lx, panelY + 27, 0xFF55FFFF, false);
        TrackMapScreen.drawMcDividerH(gg, lx, panelY + 125, lx + LEFT_COL_W);
        gg.drawString(this.font, "TRACK OPTIONS", lx, panelY + 131, 0xFFFFCC55, false);

        // Column divider
        gg.fill(listX - 6, panelY + 26, listX - 5, panelY + PANEL_H - 8, 0xFF141414);
        gg.fill(listX - 5, panelY + 26, listX - 4, panelY + PANEL_H - 8, 0xFF5E5E5E);

        // Recessed scrollable item slot panel
        TrackMapScreen.drawMcSlot(gg, listX, listY, listW, listH);

        List<Object> items = getFilteredItems();
        int visibleRows = Math.max(1, listH / ROW_H);
        int maxScroll = Math.max(0, items.size() - visibleRows);
        if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }
        if (scrollOffset < 0) {
            scrollOffset = 0;
        }

        RailSettings cur = TrackGraphSession.get().getBaseSettings();
        int contentW = maxScroll > 0 ? listW - 8 : listW - 2;

        gg.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        for (int i = 0; i <= visibleRows; i++) {
            int idx = scrollOffset + i;
            if (idx >= items.size()) {
                break;
            }
            int rx = listX + 1;
            int ry = listY + 1 + i * ROW_H;
            Object obj = items.get(idx);
            boolean hovered = mouseX >= rx && mouseX < rx + contentW && mouseY >= ry && mouseY < ry + ROW_H
                    && mouseY >= listY + 1 && mouseY < listY + listH - 1;
            boolean selected = isItemSelected(obj, cur);

            if (selected) {
                gg.fill(rx, ry, rx + contentW, ry + ROW_H - 1, 0x441AD9FF);
                drawBorder(gg, rx, ry, contentW, ROW_H - 1, 0xFF1AD9FF);
            } else if (hovered) {
                gg.fill(rx, ry, rx + contentW, ry + ROW_H - 1, 0x22FFFFFF);
            }

            if (obj instanceof TrackDefinition def) {
                String name = (def.name != null && !def.name.isEmpty()) ? def.name : def.trackID;
                String pack = (def.packName != null && !def.packName.isEmpty()) ? def.packName : "";
                int nameCol = selected ? 0xFFFFFFFF : 0xFFD8E4F0;
                gg.drawString(this.font, shortName(name, 26), rx + 5, ry + 6, nameCol, false);
                if (!pack.isEmpty()) {
                    String shortPack = shortName(pack, 10);
                    int pw = this.font.width(shortPack);
                    gg.drawString(this.font, shortPack, rx + contentW - pw - 5, ry + 6, 0xFF7D91A8, false);
                }
            } else if (obj instanceof ItemStack st) {
                if (st.isEmpty()) {
                    gg.drawString(this.font, "∅", rx + 7, ry + 6, 0xFF8899AA, false);
                    gg.drawString(this.font, "None (Air)", rx + 24, ry + 6, selected ? 0xFFFFFFFF : 0xFFD8E4F0, false);
                } else {
                    gg.renderItem(st.internal(), rx + 3, ry + 2);
                    gg.drawString(this.font, shortName(st.getDisplayName(), 28), rx + 24, ry + 6, selected ? 0xFFFFFFFF : 0xFFD8E4F0, false);
                }
            } else if (obj instanceof Gauge g) {
                gg.drawString(this.font, g.toString(), rx + 5, ry + 6, selected ? 0xFFFFFFFF : 0xFFD8E4F0, false);
                String m = String.format("%.3fm", g.value());
                int mw = this.font.width(m);
                gg.drawString(this.font, m, rx + contentW - mw - 5, ry + 6, 0xFF88EEFF, false);
            }
        }
        gg.disableScissor();

        // Scrollbar thumb
        if (maxScroll > 0) {
            int barX = listX + listW - 6;
            int trackH = listH - 2;
            int thumbH = Math.max(16, (trackH * visibleRows) / Math.max(1, items.size()));
            int thumbY = listY + 1 + ((trackH - thumbH) * scrollOffset) / maxScroll;
            gg.fill(barX, listY + 1, barX + 5, listY + listH - 1, 0xFF1A222E);
            gg.fill(barX + 1, thumbY, barX + 4, thumbY + thumbH, 0xFF5A728F);
        }

        // Live interactive 3D track preview matching IR's TrackGui
        renderTrackPreview(gg, cur);

        // Current bed icons next to the tab buttons inside the left panel? Keep clean & unobstructed!
        super.render(gg, mouseX, mouseY, partialTick);

        // Overlay mini 16x16 icons inside the left Rail Bed / Bed Fill tab buttons
        if (tabBedBtn != null && cur.railBed != null && !cur.railBed.isEmpty()) {
            gg.renderItem(cur.railBed.internal(), tabBedBtn.getX() + tabBedBtn.getWidth() - 18, tabBedBtn.getY() + 2);
        }
        if (tabFillBtn != null && cur.railBedFill != null && !cur.railBedFill.isEmpty()) {
            gg.renderItem(cur.railBedFill.internal(), tabFillBtn.getX() + tabFillBtn.getWidth() - 18, tabFillBtn.getY() + 2);
        }
    }

    private void renderTrackPreview(GuiGraphics gg, RailSettings cur) {
        TrackMapScreen.drawMcSlot(gg, prevX, prevY, prevW, prevH);

        long nowMs = System.currentTimeMillis();
        if (lastRenderMs != 0L && !draggingPreview) {
            double dtSec = Math.min(0.1, (nowMs - lastRenderMs) / 1000.0);
            previewYaw = (previewYaw + dtSec * 24.0) % 360.0;
        }
        lastRenderMs = nowMs;

        Player player = MinecraftClient.getPlayer();
        if (player == null) {
            return;
        }

        try {
            RailSettings previewSettings = cur.with(m -> {
                m.type = TrackItems.STRAIGHT;
                m.length = 3;
            });
            PlacementInfo start = new PlacementInfo(new Vec3d(0.5, 0.0, 0.5), TrackDirection.NONE, 0f, null);
            RailInfo previewInfo = new RailInfo(previewSettings, start, null, SwitchState.NONE, SwitchState.NONE, 0, true);

            gg.flush();
            gg.enableScissor(prevX + 1, prevY + 1, prevX + prevW - 1, prevY + prevH - 1);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

            gg.pose().pushPose();
            RenderState state = new RenderState(gg.pose())
                    .depth_test(true)
                    .stage(RenderContext.Stage.GUI);

            double gaugeScale = Math.max(0.4, cur.gauge.scale());
            double scale = (Math.min(prevW, prevH) * 0.23 / Math.max(0.75, Math.min(1.5, gaugeScale))) * previewZoom;

            state.translate(prevX + prevW * 0.5, prevY + prevH * 0.54, 200.0);
            state.rotate(90.0, 1.0, 0.0, 0.0);
            state.scale(-scale, scale, scale);
            state.translate(0.0, 0.0, -1.0);
            state.rotate(previewPitch, 1.0, 0.0, 0.0);
            state.translate(0.0, 0.0, 1.0);
            state.rotate(previewYaw, 0.0, 1.0, 0.0);
            state.translate(0.0, 0.0, -1.0);

            RailRender railRender = RailRender.get(previewInfo);
            railRender.renderRailModel(state);
            state.translate(-0.5, 0.0, -0.5);
            railRender.renderRailBase(state);

            if (cur.railBedFill != null && !cur.railBedFill.isEmpty()) {
                String fillKey = previewInfo.uniqueID + "|" + BuiltInRegistries.ITEM.getKey(cur.railBedFill.internal().getItem());
                if (!fillKey.equals(cachedFillKey) || cachedFillModel == null) {
                    StandardModel model = new StandardModel();
                    for (TrackBase tb : previewInfo.getBuilder(player.getWorld()).getTracksForRender()) {
                        Vec3i pos = tb.getPos();
                        model.addItemBlock(cur.railBedFill, new Matrix4().translate(pos.x, pos.y - 1, pos.z));
                    }
                    cachedFillKey = fillKey;
                    cachedFillModel = model;
                }
                cachedFillModel.render(state);
            }

            gg.pose().popPose();
            gg.disableScissor();
        } catch (Throwable ignored) {
            try {
                gg.disableScissor();
            } catch (Throwable ignored2) {
            }
        }

        gg.drawString(this.font, "3D Preview (drag to rotate, scroll to zoom)", prevX + 4, prevY + 3, 0xFF7D91A8, false);
    }

    private boolean isItemSelected(Object obj, RailSettings cur) {
        if (obj instanceof TrackDefinition def) {
            return def.trackID != null && def.trackID.equals(cur.track);
        }
        if (obj instanceof ItemStack st) {
            ItemStack active = (activeCategory == Category.RAIL_BED) ? cur.railBed : cur.railBedFill;
            if (st.isEmpty()) {
                return active == null || active.isEmpty();
            }
            return active != null && !active.isEmpty()
                    && st.internal().getItem() == active.internal().getItem();
        }
        if (obj instanceof Gauge g) {
            return g.equals(cur.gauge);
        }
        return false;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= prevX && mx < prevX + prevW && my >= prevY && my < prevY + prevH) {
            draggingPreview = true;
            dragLastX = mx;
            dragLastY = my;
            return true;
        }
        if (button == 0 && mx >= listX + 1 && mx < listX + listW - 1 && my >= listY + 1 && my < listY + listH - 1) {
            int rowIdx = (int) ((my - (listY + 1)) / ROW_H);
            int idx = scrollOffset + rowIdx;
            List<Object> items = getFilteredItems();
            if (idx >= 0 && idx < items.size()) {
                applySelection(items.get(idx));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingPreview && button == 0) {
            previewYaw = (previewYaw + (mx - dragLastX) * 0.8) % 360.0;
            previewPitch = Math.max(20.0, Math.min(85.0, previewPitch + (my - dragLastY) * 0.6));
            dragLastX = mx;
            dragLastY = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (draggingPreview && button == 0) {
            draggingPreview = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void applySelection(Object obj) {
        TrackGraphSession s = TrackGraphSession.get();
        RailSettings cur = s.getBaseSettings();
        if (obj instanceof TrackDefinition def) {
            s.setBaseSettings(cur.with(m -> m.track = def.trackID));
            showToast("Track: " + shortName((def.name != null && !def.name.isEmpty()) ? def.name : def.trackID, 20));
        } else if (obj instanceof ItemStack st) {
            ItemStack chosen = st.isEmpty() ? ItemStack.EMPTY : st.copy();
            if (activeCategory == Category.RAIL_BED) {
                s.setBaseSettings(cur.with(m -> m.railBed = chosen));
                showToast("Rail Bed: " + (chosen.isEmpty() ? "None" : chosen.getDisplayName()));
            } else {
                s.setBaseSettings(cur.with(m -> m.railBedFill = chosen));
                showToast("Bed Fill: " + (chosen.isEmpty() ? "None" : chosen.getDisplayName()));
            }
        } else if (obj instanceof Gauge g) {
            s.setBaseSettings(cur.with(m -> m.gauge = g));
            showToast("Gauge: " + g.toString());
        }
        syncLabels();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (mx >= prevX && mx < prevX + prevW && my >= prevY && my < prevY + prevH) {
            if (scrollY > 0) {
                previewZoom = Math.min(2.2, previewZoom * 1.12);
            } else if (scrollY < 0) {
                previewZoom = Math.max(0.5, previewZoom / 1.12);
            }
            return true;
        }
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            if (scrollY < 0) {
                scrollOffset += 2;
            } else if (scrollY > 0) {
                scrollOffset -= 2;
            }
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parentScreen);
    }

    private static void drawBorder(GuiGraphics gg, int x, int y, int w, int h, int col) {
        gg.fill(x, y, x + w, y + 1, col);
        gg.fill(x, y + h - 1, x + w, y + h, col);
        gg.fill(x, y, x + 1, y + h, col);
        gg.fill(x + w - 1, y, x + w, y + h, col);
    }
}
