package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.editor.TrackSettingsScreen;
import irstudio.core.graph.TrackGraphSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TopMenuBarUi {
    private static final int COLOR_BAR = 0xE8242424;

    private final TrackMapScreen screen;
    private TrackMapScreen.TopMenu openTopMenu = TrackMapScreen.TopMenu.NONE;

    private Button editMenuBtn;
    private Button viewMenuBtn;
    private Button snapMenuBtn;
    private Button trackMenuBtn;
    private final List<Button> editMenuWidgets = new ArrayList<>();
    private final List<Button> viewMenuWidgets = new ArrayList<>();
    private final List<Button> snapMenuWidgets = new ArrayList<>();
    private final List<Button> trackMenuWidgets = new ArrayList<>();
    private final List<Integer> topBarDividers = new ArrayList<>();

    private int menuPopX0, menuPopY0, menuPopW, menuPopH;
    private int editMenuDivY = -1;
    private int topStatusLeftBound, topStatusRightBound;
    private int brandX0, brandW;
    private String brandText = "IR Studio 1";

    private Button undoBtn;
    private Button redoBtn;
    private Button delSelGuideBtn;
    private Button clearScaleGuidesBtn;
    private Button clearAngleGuidesBtn;
    private Button clearAllGuidesBtn;
    private Button viewRotButton;
    private Button mapModeBtn;
    private Button dimsButton;
    private Button uiScaleButton;
    private Button gridButton;
    private Button flatYButton;
    private Button gradeButton;
    private Button styleBtn;

    public TopMenuBarUi(TrackMapScreen screen) {
        this.screen = screen;
    }

    public TrackMapScreen.TopMenu openMenu() {
        return openTopMenu;
    }

    public boolean isPointInsideMenu(double mx, double my) {
        return openTopMenu != TrackMapScreen.TopMenu.NONE
                && StudioGuiChrome.isInsideRect(mx, my, menuPopX0, menuPopY0, menuPopW, menuPopH);
    }

    public boolean overlapsLeftInspector(int inspRightEdge) {
        return openTopMenu != TrackMapScreen.TopMenu.NONE && menuPopX0 < inspRightEdge + 4;
    }

    public void setMapModeLabel(String text) {
        if (mapModeBtn != null) mapModeBtn.setMessage(Component.literal(text));
    }

    public void setGridLabel(String text) {
        if (gridButton != null) gridButton.setMessage(Component.literal(text));
    }

    public void setElevationLabel(String text) {
        if (flatYButton != null) flatYButton.setMessage(Component.literal(text));
    }

    public void setUiScaleLabel(String text) {
        if (uiScaleButton != null) uiScaleButton.setMessage(Component.literal(text));
    }

    public void initTopBar(int screenWidth, Font font) {
        editMenuWidgets.clear();
        viewMenuWidgets.clear();
        snapMenuWidgets.clear();
        trackMenuWidgets.clear();
        topBarDividers.clear();

        int h = 18;
        int ty = 4;

        int wEdit = StudioGuiChrome.fitBtnW(font, 40, "Edit ▾", "Edit ▴");
        int wView = StudioGuiChrome.fitBtnW(font, 42, "View ▾", "View ▴");
        int wSnap = StudioGuiChrome.fitBtnW(font, 42, "Snap ▾", "Snap ▴");
        int wTrack = StudioGuiChrome.fitBtnW(font, 46, "Track ▾", "Track ▴");
        int wBuild = StudioGuiChrome.fitBtnW(font, 44, "Build");
        int menusW = wEdit + 2 + wView + 2 + wSnap + 2 + wTrack;

        String fullBrand = "IR Studio 1";
        String shortBrand = "IR 1";
        int fullBrandW = font.width(fullBrand) + 8;
        int shortBrandW = font.width(shortBrand) + 8;
        brandX0 = 8;
        if (brandX0 + fullBrandW + 10 + menusW + 12 + wBuild + 6 <= screenWidth) {
            brandText = fullBrand;
            brandW = fullBrandW;
        } else if (brandX0 + shortBrandW + 10 + menusW + 12 + wBuild + 6 <= screenWidth) {
            brandText = shortBrand;
            brandW = shortBrandW;
        } else {
            brandText = "";
            brandW = 0;
        }

        int buildX = screenWidth - wBuild - 6;
        topBarDividers.add(buildX - 5);

        int lx;
        if (brandW > 0) {
            topBarDividers.add(brandX0 + brandW + 2);
            lx = brandX0 + brandW + 7;
        } else {
            lx = 6;
        }

        editMenuBtn = Button.builder(Component.literal("Edit ▾"), b -> toggleMenu(TrackMapScreen.TopMenu.EDIT, screenWidth, TrackMapScreen.TOP_BAR_H))
                .bounds(lx, ty, wEdit, h).build();
        screen.addUiWidget(editMenuBtn);
        lx += wEdit + 2;

        viewMenuBtn = Button.builder(Component.literal("View ▾"), b -> toggleMenu(TrackMapScreen.TopMenu.VIEW, screenWidth, TrackMapScreen.TOP_BAR_H))
                .bounds(lx, ty, wView, h).build();
        screen.addUiWidget(viewMenuBtn);
        lx += wView + 2;

        snapMenuBtn = Button.builder(Component.literal("Snap ▾"), b -> toggleMenu(TrackMapScreen.TopMenu.SNAP, screenWidth, TrackMapScreen.TOP_BAR_H))
                .bounds(lx, ty, wSnap, h).build();
        screen.addUiWidget(snapMenuBtn);
        lx += wSnap + 2;

        trackMenuBtn = Button.builder(Component.literal("Track ▾"), b -> toggleMenu(TrackMapScreen.TopMenu.TRACK, screenWidth, TrackMapScreen.TOP_BAR_H))
                .bounds(lx, ty, wTrack, h).build();
        screen.addUiWidget(trackMenuBtn);
        lx += wTrack;

        topStatusLeftBound = lx + 8;
        topStatusRightBound = buildX - 9;
        screen.addUiWidget(Button.builder(Component.literal("Build"), b -> screen.commitAndClose())
                .bounds(buildX, ty, wBuild, h).build());
    }

    public void initDropdowns(int screenWidth, int topBarH) {
        int menuItemH = 18;
        int editW = 158;
        int viewW = 160;
        int snapW = 156;
        int trackW = 156;

        // Edit dropdown
        undoBtn = Button.builder(Component.literal("Undo (Ctrl+Z)"), b -> TrackGraphSession.get().undo())
                .bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, undoBtn);
        redoBtn = Button.builder(Component.literal("Redo (Ctrl+Y)"), b -> TrackGraphSession.get().redo())
                .bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, redoBtn);
        addMenuWidget(editMenuWidgets, Button.builder(Component.literal("Clear Graph"), b -> {
            TrackGraphSession.get().clear();
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, editW, menuItemH).build());
        delSelGuideBtn = Button.builder(Component.literal("Delete Selected Guide"), b -> {
            if (MeasureGuideStore.get().deleteSelected()) {
                screen.showToast("Removed selected guide");
            }
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, delSelGuideBtn);
        clearScaleGuidesBtn = Button.builder(Component.literal("Clear Scale Guides"), b -> {
            int count = MeasureGuideStore.get().clearRulers();
            screen.clearPendingRulerStart();
            screen.showToast(count > 0 ? "Cleared " + count + " scale guide(s)" : "No scale guides to clear");
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, clearScaleGuidesBtn);
        clearAngleGuidesBtn = Button.builder(Component.literal("Clear Angle Guides"), b -> {
            int count = MeasureGuideStore.get().clearProtractors();
            screen.clearPendingProtractors();
            screen.showToast(count > 0 ? "Cleared " + count + " angle guide(s)" : "No angle guides to clear");
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, clearAngleGuidesBtn);
        clearAllGuidesBtn = Button.builder(Component.literal("Clear All Guides"), b -> {
            MeasureGuideStore.get().clearAll();
            screen.resetPendingGuidePlacement();
            screen.showToast("Cleared all placed scales & protractors");
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, clearAllGuidesBtn);

        // View dropdown
        addMenuWidget(viewMenuWidgets, Button.builder(Component.literal("Center on Player"), b -> {
            screen.centerOnPlayer();
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, viewW, menuItemH).build());
        addMenuWidget(viewMenuWidgets, Button.builder(Component.literal("Fit to Graph"), b -> {
            screen.fitViewToGraph();
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }).bounds(0, 0, viewW, menuItemH).build());

        viewRotButton = Button.builder(Component.literal("Orient: " + screen.camera().orientationLabel()), b -> {
            screen.camera().rotateQuarterTurn(Minecraft.getInstance().gameDirectory);
            b.setMessage(Component.literal("Orient: " + screen.camera().orientationLabel()));
            screen.showToast("Map orientation: " + screen.camera().orientationLabel() + " (saved)");
        }).bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, viewRotButton);

        mapModeBtn = Button.builder(Component.literal("Map: " + MapRegionCache.get().getViewMode().label), b -> screen.cycleMapViewMode())
                .bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, mapModeBtn);
        dimsButton = Button.builder(Component.literal(screen.dimsLabel()), b -> {
            screen.toggleDimensions();
            b.setMessage(Component.literal(screen.dimsLabel()));
        }).bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, dimsButton);
        uiScaleButton = Button.builder(Component.literal(screen.uiScaleMenuLabel()), b -> screen.cycleStudioGuiScale())
                .bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, uiScaleButton);

        // Snap dropdown
        gridButton = Button.builder(Component.literal(screen.gridLabel()), b -> screen.cycleGridStep())
                .bounds(0, 0, snapW, menuItemH).build();
        addMenuWidget(snapMenuWidgets, gridButton);
        flatYButton = Button.builder(Component.literal(screen.elevationModeLabel()), b -> screen.cycleElevationMode())
                .bounds(0, 0, snapW, menuItemH).build();
        addMenuWidget(snapMenuWidgets, flatYButton);

        // Track dropdown
        gradeButton = Button.builder(Component.literal(screen.gradeLabel()), b -> {
            TrackGraphSession.GradeMode next = TrackGraphSession.get().cycleGradeMode();
            b.setMessage(Component.literal(screen.gradeLabel()));
            String hint = switch (next) {
                case OFF -> "Terrain Grading: OFF";
                case SLOPE_1_1 -> "Terrain Grading: 1:1 (45° Slopes & Valleys)";
                case SLOPE_1_2 -> "Terrain Grading: 1:2 (Gentle Slopes & Valleys)";
            };
            screen.showToast(hint);
        }).bounds(0, 0, trackW, menuItemH).build();
        addMenuWidget(trackMenuWidgets, gradeButton);
        styleBtn = Button.builder(Component.literal("Track Style... (B)"), b -> {
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
            Minecraft.getInstance().setScreen(new TrackSettingsScreen(screen));
        }).bounds(0, 0, trackW, menuItemH).build();
        addMenuWidget(trackMenuWidgets, styleBtn);

        setOpenMenu(openTopMenu, screenWidth, topBarH);
    }

    private void addMenuWidget(List<Button> list, Button btn) {
        list.add(btn);
        screen.addUiWidget(btn);
    }

    public void toggleMenu(TrackMapScreen.TopMenu menu, int screenWidth, int topBarH) {
        setOpenMenu(openTopMenu == menu ? TrackMapScreen.TopMenu.NONE : menu, screenWidth, topBarH);
    }

    public void setOpenMenu(TrackMapScreen.TopMenu menu, int screenWidth, int topBarH) {
        TrackMapScreen.TopMenu target = (menu != null) ? menu : TrackMapScreen.TopMenu.NONE;
        this.openTopMenu = target;
        if (target != TrackMapScreen.TopMenu.NONE) {
            screen.closePresetsIfOpen();
        }

        TrackGraphSession session = TrackGraphSession.get();
        boolean isEdit = (target == TrackMapScreen.TopMenu.EDIT);
        boolean isView = (target == TrackMapScreen.TopMenu.VIEW);
        boolean isSnap = (target == TrackMapScreen.TopMenu.SNAP);
        boolean isTrack = (target == TrackMapScreen.TopMenu.TRACK);

        for (Button b : editMenuWidgets) {
            b.visible = isEdit;
            b.active = isEdit;
        }
        syncDropdownState(session);
        for (Button b : viewMenuWidgets) {
            b.visible = isView;
            b.active = isView;
        }
        for (Button b : snapMenuWidgets) {
            b.visible = isSnap;
            b.active = isSnap;
        }
        for (Button b : trackMenuWidgets) {
            b.visible = isTrack;
            b.active = isTrack;
        }

        if (editMenuBtn != null) editMenuBtn.setMessage(Component.literal(isEdit ? "Edit ▴" : "Edit ▾"));
        if (viewMenuBtn != null) viewMenuBtn.setMessage(Component.literal(isView ? "View ▴" : "View ▾"));
        if (snapMenuBtn != null) snapMenuBtn.setMessage(Component.literal(isSnap ? "Snap ▴" : "Snap ▾"));
        if (trackMenuBtn != null) trackMenuBtn.setMessage(Component.literal(isTrack ? "Track ▴" : "Track ▾"));

        List<Button> activeList = switch (target) {
            case EDIT -> editMenuWidgets;
            case VIEW -> viewMenuWidgets;
            case SNAP -> snapMenuWidgets;
            case TRACK -> trackMenuWidgets;
            case NONE -> Collections.emptyList();
        };
        Button trigger = switch (target) {
            case EDIT -> editMenuBtn;
            case VIEW -> viewMenuBtn;
            case SNAP -> snapMenuBtn;
            case TRACK -> trackMenuBtn;
            case NONE -> null;
        };
        if (trigger != null && !activeList.isEmpty()) {
            int pad = 5;
            int itemW = activeList.get(0).getWidth();
            int itemH = activeList.get(0).getHeight();
            int gap = 2;
            boolean hasEditGuidesSection = (target == TrackMapScreen.TopMenu.EDIT && activeList.size() > 3);
            int extraGap = hasEditGuidesSection ? 16 : 0;
            menuPopW = itemW + pad * 2;
            menuPopH = activeList.size() * itemH + (activeList.size() - 1) * gap + extraGap + pad * 2;
            menuPopX0 = Math.max(4, Math.min(screenWidth - menuPopW - 4, trigger.getX()));
            menuPopY0 = topBarH + 2;
            int iy = menuPopY0 + pad;
            editMenuDivY = -1;
            for (int idx = 0; idx < activeList.size(); idx++) {
                if (hasEditGuidesSection && idx == 3) {
                    editMenuDivY = iy + 2;
                    iy += extraGap;
                }
                activeList.get(idx).setPosition(menuPopX0 + pad, iy);
                iy += itemH + gap;
            }
        } else {
            menuPopW = 0;
            menuPopH = 0;
            editMenuDivY = -1;
        }
        screen.syncInspectorWidgets(session);
    }

    public void syncDropdownState(TrackGraphSession session) {
        MeasureGuideStore guideStore = MeasureGuideStore.get();
        boolean isEditMenuOpen = (openTopMenu == TrackMapScreen.TopMenu.EDIT);
        if (undoBtn != null) undoBtn.active = isEditMenuOpen && session.canUndo();
        if (redoBtn != null) redoBtn.active = isEditMenuOpen && session.canRedo();
        if (delSelGuideBtn != null) delSelGuideBtn.active = isEditMenuOpen && guideStore.hasSelection();
        if (clearScaleGuidesBtn != null) clearScaleGuidesBtn.active = isEditMenuOpen && guideStore.hasRulers();
        if (clearAngleGuidesBtn != null) clearAngleGuidesBtn.active = isEditMenuOpen && guideStore.hasProtractors();
        if (clearAllGuidesBtn != null) clearAllGuidesBtn.active = isEditMenuOpen && !guideStore.isEmpty();
    }

    public void renderTopBar(GuiGraphics gg, Font font, int screenWidth, int topBarH,
                      String rotLabel, String gridLabel, String elevSummary) {
        gg.fill(0, 0, screenWidth, topBarH, COLOR_BAR);
        gg.fill(0, 0, screenWidth, 1, 0xFF4A4A4A);
        gg.fill(0, topBarH - 1, screenWidth, topBarH, 0xFF000000);
        for (int dx : topBarDividers) {
            gg.fill(dx, 5, dx + 1, topBarH - 5, 0xFF141414);
            gg.fill(dx + 1, 5, dx + 2, topBarH - 5, 0xFF5E5E5E);
        }
        if (brandW > 0) {
            gg.drawString(font, brandText, brandX0 + 2, 9, 0xFFE6E6E6, false);
        }

        int availStatusW = topStatusRightBound - topStatusLeftBound;
        if (availStatusW >= 64) {
            String status = String.format("%s · %s · %s · %s",
                    rotLabel, MapRegionCache.get().getViewMode().label, gridLabel, elevSummary);
            if (font.width(status) + 12 > availStatusW) {
                status = String.format("%s · %s · %s",
                        rotLabel, MapRegionCache.get().getViewMode().label, elevSummary);
            }
            if (font.width(status) + 12 > availStatusW) {
                status = String.format("%s · %s", rotLabel, elevSummary);
            }
            int sw = font.width(status) + 12;
            if (sw <= availStatusW) {
                int sx = topStatusRightBound - sw;
                StudioGuiChrome.drawMcSlot(gg, sx, 4, sw, 18);
                gg.drawString(font, status, sx + 6, 9, 0xFFD0D8E0, false);
            }
        }
    }

    public void renderDropdownPanel(GuiGraphics gg, Font font) {
        if (openTopMenu != TrackMapScreen.TopMenu.NONE) {
            StudioGuiChrome.drawMcPanel(gg, menuPopX0, menuPopY0, menuPopW, menuPopH);
            if (openTopMenu == TrackMapScreen.TopMenu.EDIT && editMenuDivY > 0) {
                StudioGuiChrome.drawMcDividerH(gg, menuPopX0 + 6, editMenuDivY, menuPopX0 + menuPopW - 6);
                gg.drawString(font, "GUIDES", menuPopX0 + 7, editMenuDivY + 5, 0xFFFFCC55, false);
            }
        }
    }
}
