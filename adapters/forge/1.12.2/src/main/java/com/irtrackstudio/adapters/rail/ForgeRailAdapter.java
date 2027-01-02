package com.irtrackstudio.adapters.rail;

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
import com.irtrackstudio.adapters.math.CamVec3d;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.rail.IRailAdapter;
import irstudio.core.adapters.rail.IRailBedItem;
import irstudio.core.adapters.rail.IRailDefinition;
import irstudio.core.adapters.rail.IRailGauge;
import irstudio.core.adapters.rail.IRailInfo;
import irstudio.core.adapters.rail.IRailSettings;
import irstudio.core.adapters.rail.OffhandImportResult;
import irstudio.core.adapters.rail.RailDirection;
import irstudio.core.adapters.rail.RailTrackType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.util.ResourceLocation;
import util.Matrix4;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Forge 1.12.2 implementation of {@link IRailAdapter}.
 */
public final class ForgeRailAdapter implements IRailAdapter {
    public static final ForgeRailAdapter INSTANCE = new ForgeRailAdapter();

    private String cachedFillKey = null;
    private StandardModel cachedFillModel = null;

    private ForgeRailAdapter() {
    }

    @Override
    public IRailSettings defaultSettings() {
        return new ForgeRailSettings(new RailSettings(
                Gauge.from(Gauge.STANDARD),
                "default",
                TrackItems.CUSTOM,
                10,
                90f,
                1f,
                TrackPositionType.SMOOTH,
                TrackSmoothing.BOTH,
                TrackDirection.NONE,
                ItemStack.EMPTY,
                ItemStack.EMPTY,
                false,
                false,
                1,
                1
        ));
    }

    @Override
    public List<IRailDefinition> getTrackDefinitions() {
        List<IRailDefinition> out = new ArrayList<IRailDefinition>();
        List<TrackDefinition> defs = DefinitionManager.getTracks();
        if (defs != null) {
            Set<String> seenTracks = new HashSet<String>();
            for (TrackDefinition d : defs) {
                if (d == null || d.trackID == null) {
                    continue;
                }
                if (seenTracks.add(d.trackID)) {
                    out.add(new ForgeRailDefinition(d));
                }
            }
        }
        return out;
    }

    @Override
    public List<IRailGauge> getGauges() {
        List<IRailGauge> out = new ArrayList<IRailGauge>();
        List<Gauge> gauges = Gauge.values();
        if (gauges != null) {
            Set<Long> seenGaugeVals = new HashSet<Long>();
            Set<String> seenGaugeNames = new HashSet<String>();
            for (Gauge g : gauges) {
                if (g == null) {
                    continue;
                }
                long key = Math.round(g.value() * 10000.0);
                if (seenGaugeVals.add(key) && seenGaugeNames.add(g.toString())) {
                    out.add(new ForgeRailGauge(g));
                }
            }
        }
        return out;
    }

    @Override
    public List<IRailBedItem> getRailBedItems() {
        List<IRailBedItem> out = new ArrayList<IRailBedItem>();
        out.add(ForgeRailBedItem.EMPTY);

        List<ItemStack> nonEmptyBeds = new ArrayList<ItemStack>();
        List<ItemStack> enumerated = IRFuzzy.IR_RAIL_BED.enumerate();
        if (enumerated != null) {
            Set<String> seenItems = new HashSet<String>();
            Set<String> seenNames = new HashSet<String>();
            for (ItemStack candidate : enumerated) {
                if (candidate == null || candidate.isEmpty()) {
                    continue;
                }
                Item item = candidate.internal.getItem();
                ResourceLocation regName = item.getRegistryName();
                String itemKey = (regName != null ? regName.toString() : item.getTranslationKey())
                        + "@" + candidate.internal.getMetadata();
                String normName = candidate.getDisplayName().trim().toLowerCase(Locale.ROOT);
                if (!seenItems.add(itemKey) || !seenNames.add(normName)) {
                    continue;
                }
                ItemStack single = candidate.copy();
                single.internal.setCount(1);
                nonEmptyBeds.add(single);
            }
        }
        nonEmptyBeds.sort(Comparator.comparing(st -> st.getDisplayName().toLowerCase(Locale.ROOT)));
        for (ItemStack st : nonEmptyBeds) {
            out.add(new ForgeRailBedItem(st));
        }
        return out;
    }

    @Override
    public IRailInfo createStraightInfo(IRailSettings base, int length, IVec3d startPos, float startYaw) {
        RailSettings rawBase = ForgeRailSettings.unwrap(base);
        RailSettings straightSettings = rawBase.with(b -> {
            b.type = TrackItems.STRAIGHT;
            b.length = length;
        });
        PlacementInfo startInfo = new PlacementInfo(CamVec3d.unwrap(startPos), TrackDirection.NONE, startYaw, null);
        RailInfo info = new RailInfo(straightSettings, startInfo, null, SwitchState.NONE, SwitchState.NONE, 0);
        return new ForgeRailInfo(info);
    }

    @Override
    public IRailInfo createCurveInfo(
            IRailSettings base,
            RailTrackType type,
            int length,
            IVec3d startPos,
            RailDirection startDir,
            float startYaw,
            IVec3d startCtrl,
            IVec3d endPos,
            RailDirection endDir,
            float endYaw,
            IVec3d endCtrl
    ) {
        RailSettings rawBase = ForgeRailSettings.unwrap(base);
        TrackItems irType = toTrackItems(type);
        RailSettings curveSettings = rawBase.with(b -> {
            b.type = irType;
            b.length = length;
        });
        PlacementInfo startInfo = new PlacementInfo(
                CamVec3d.unwrap(startPos),
                toTrackDirection(startDir),
                startYaw,
                CamVec3d.unwrap(startCtrl)
        );
        PlacementInfo endInfo = new PlacementInfo(
                CamVec3d.unwrap(endPos),
                toTrackDirection(endDir),
                endYaw,
                CamVec3d.unwrap(endCtrl)
        );
        RailInfo info = new RailInfo(curveSettings, startInfo, endInfo, SwitchState.NONE, SwitchState.NONE, 0);
        return new ForgeRailInfo(info);
    }

    public IRailInfo wrapRailInfo(RailInfo nativeRailInfo) {
        if (nativeRailInfo == null) {
            return null;
        }
        return new ForgeRailInfo(nativeRailInfo);
    }

    @Override
    public OffhandImportResult importFromOffhand(IRailSettings current, boolean targetBedFill) {
        Player p = MinecraftClient.getPlayer();
        if (p == null) {
            return new OffhandImportResult(null, null);
        }
        ItemStack offhand = p.getHeldItem(Player.Hand.SECONDARY);
        if (offhand == null || offhand.isEmpty()) {
            return new OffhandImportResult(null, "Offhand is empty");
        }
        ResourceLocation regName = offhand.internal.getItem().getRegistryName();
        String itemDesc = regName != null ? regName.toString() : offhand.internal.getItem().getTranslationKey();
        if (itemDesc.contains("immersiverailroading") && itemDesc.contains("track")) {
            RailSettings imported = RailSettings.from(offhand);
            if (imported != null) {
                return new OffhandImportResult(new ForgeRailSettings(imported), "Imported settings from IR Blueprint");
            }
        }
        if (offhand.internal.getItem() instanceof ItemBlock) {
            RailSettings cur = ForgeRailSettings.unwrap(current);
            ItemStack single = offhand.copy();
            single.internal.setCount(1);
            if (targetBedFill) {
                return new OffhandImportResult(
                        new ForgeRailSettings(cur.with(m -> m.railBedFill = single)),
                        "Bed Fill: " + single.getDisplayName()
                );
            } else {
                return new OffhandImportResult(
                        new ForgeRailSettings(cur.with(m -> m.railBed = single)),
                        "Rail Bed: " + single.getDisplayName()
                );
            }
        }
        return new OffhandImportResult(null, "Hold an IR Blueprint or block in offhand");
    }

    @Override
    public void renderBedIcon(IGraphicsContext gg, IRailBedItem item, int x, int y) {
        if (item == null || item.isEmpty()) {
            return;
        }
        if (item instanceof ForgeRailBedItem) {
            gg.renderItem(((ForgeRailBedItem) item).nativeStack().internal, x, y);
        }
    }

    @Override
    public void renderTrackPreview(
            IGraphicsContext gg,
            IRailSettings settings,
            int x,
            int y,
            int width,
            int height,
            double previewYaw,
            double previewPitch,
            double previewZoom
    ) {
        Player player = MinecraftClient.getPlayer();
        if (player == null) {
            return;
        }

        RailSettings cur = ForgeRailSettings.unwrap(settings);
        try {
            RailSettings previewSettings = cur.with(m -> {
                m.type = TrackItems.STRAIGHT;
                m.length = 3;
            });
            PlacementInfo start = new PlacementInfo(new Vec3d(0.5, 0.0, 0.5), TrackDirection.NONE, 0f, null);
            RailInfo previewInfo = new RailInfo(previewSettings, start, null, SwitchState.NONE, SwitchState.NONE, 0, true);

            gg.flush();
            gg.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
            gg.clearDepthBuffer();

            gg.pushPose();
            RenderState state = new RenderState()
                    .depth_test(true)
                    .stage(RenderContext.Stage.GUI);

            double gaugeScale = Math.max(0.4, cur.gauge.scale());
            double scale = (Math.min(width, height) * 0.23 / Math.max(0.75, Math.min(1.5, gaugeScale))) * previewZoom;

            state.translate(x + width * 0.5, y + height * 0.54, 200.0);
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
                Item fillItem = cur.railBedFill.internal.getItem();
                String fillKey = previewInfo.uniqueID + "|" + fillItem.getRegistryName() + "@" + cur.railBedFill.internal.getMetadata();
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

            gg.popPose();
            gg.disableScissor();
        } catch (Throwable ignored) {
            try {
                gg.disableScissor();
            } catch (Throwable ignored2) {
            }
        }
    }

    private static TrackItems toTrackItems(RailTrackType type) {
        if (type == null) {
            return TrackItems.CUSTOM;
        }
        switch (type) {
            case STRAIGHT:
                return TrackItems.STRAIGHT;
            case SWITCH:
                return TrackItems.SWITCH;
            case CUSTOM:
                return TrackItems.CUSTOM;
            default:
                return TrackItems.CUSTOM;
        }
    }

    private static TrackDirection toTrackDirection(RailDirection dir) {
        if (dir == null) {
            return TrackDirection.NONE;
        }
        switch (dir) {
            case LEFT:
                return TrackDirection.LEFT;
            case RIGHT:
                return TrackDirection.RIGHT;
            case NONE:
                return TrackDirection.NONE;
            default:
                return TrackDirection.NONE;
        }
    }
}
