package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.editor.TrackSettingsScreen;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IButton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TopMenuBarUi {
    private static final int COLOR_BAR = 0xE8242424;

    private final TrackMapScreen screen;
    private TrackMapScreen.TopMenu openTopMenu = TrackMapScreen.TopMenu.NONE;

    private IButton editMenuBtn;
    private IButton viewMenuBtn;
    private IButton snapMenuBtn;
    private IButton trackMenuBtn;
    private final List<IButton> editMenuWidgets = new ArrayList<>();
    private final List<IButton> viewMenuWidgets = new ArrayList<>();
    private final List<IButton> snapMenuWidgets = new ArrayList<>();
    private final List<IButton> trackMenuWidgets = new ArrayList<>();
    private final List<Integer> topBarDividers = new ArrayList<>();

    private int menuPopX0, menuPopY0, menuPopW, menuPopH;
    private int editMenuDivY = -1;
    private int topStatusLeftBound, topStatusRightBound;
    private int brandX0, brandW;
    private String brandText = "IR Studio 1";

    private IButton undoBtn;
    private IButton redoBtn;
    private IButton delSelGuideBtn;
    private IButton clearScaleGuidesBtn;
    private IButton clearAngleGuidesBtn;
    private IButton clearAllGuidesBtn;
    private IButton viewRotButton;
    private IButton mapModeBtn;
    private IButton dimsButton;
    private IButton uiScaleButton;
    private IButton gridButton;
    private IButton flatYButton;
    private IButton gradeButton;
    private IButton styleBtn;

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
        if (mapModeBtn != null) mapModeBtn.setMessage(text);
    }

    public void setGridLabel(String text) {
        if (gridButton != null) gridButton.setMessage(text);
    }

    public void setElevationLabel(String text) {
        if (flatYButton != null) flatYButton.setMessage(text);
    }

    public void setUiScaleLabel(String text) {
        if (uiScaleButton != null) uiScaleButton.setMessage(text);
    }

    public void initTopBar(int screenWidth, IFont font) {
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

        editMenuBtn = screen.gui().createButton("Edit ▾", lx, ty, wEdit, h, b -> toggleMenu(TrackMapScreen.TopMenu.EDIT, screenWidth, TrackMapScreen.TOP_BAR_H));
        screen.addUiWidget(editMenuBtn);
        lx += wEdit + 2;

        viewMenuBtn = screen.gui().createButton("View ▾", lx, ty, wView, h, b -> toggleMenu(TrackMapScreen.TopMenu.VIEW, screenWidth, TrackMapScreen.TOP_BAR_H));
        screen.addUiWidget(viewMenuBtn);
        lx += wView + 2;

        snapMenuBtn = screen.gui().createButton("Snap ▾", lx, ty, wSnap, h, b -> toggleMenu(TrackMapScreen.TopMenu.SNAP, screenWidth, TrackMapScreen.TOP_BAR_H));
        screen.addUiWidget(snapMenuBtn);
        lx += wSnap + 2;

        trackMenuBtn = screen.gui().createButton("Track ▾", lx, ty, wTrack, h, b -> toggleMenu(TrackMapScreen.TopMenu.TRACK, screenWidth, TrackMapScreen.TOP_BAR_H));
        screen.addUiWidget(trackMenuBtn);
        lx += wTrack;

        topStatusLeftBound = lx + 8;
        topStatusRightBound = buildX - 9;
        screen.addUiWidget(screen.gui().createButton("Build", buildX, ty, wBuild, h, b -> screen.commitAndClose()));
    }

    public void initDropdowns(int screenWidth, int topBarH) {
        int menuItemH = 18;
        int editW = 158;
        int viewW = 160;
        int snapW = 156;
        int trackW = 156;

        // Edit dropdown
        undoBtn = screen.gui().createButton("Undo (Ctrl+Z)", 0, 0, editW, menuItemH, b -> TrackGraphSession.get().undo());
        addMenuWidget(editMenuWidgets, undoBtn);
        redoBtn = screen.gui().createButton("Redo (Ctrl+Y)", 0, 0, editW, menuItemH, b -> TrackGraphSession.get().redo());
        addMenuWidget(editMenuWidgets, redoBtn);
        addMenuWidget(editMenuWidgets, screen.gui().createButton("Clear Graph", 0, 0, editW, menuItemH, b -> {
            TrackGraphSession.get().clear();
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }));
        delSelGuideBtn = screen.gui().createButton("Delete Selected Guide", 0, 0, editW, menuItemH, b -> {
            if (MeasureGuideStore.get().deleteSelected()) {
                screen.showToast("Removed selected guide");
            }
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        });
        addMenuWidget(editMenuWidgets, delSelGuideBtn);
        clearScaleGuidesBtn = screen.gui().createButton("Clear Scale Guides", 0, 0, editW, menuItemH, b -> {
            int count = MeasureGuideStore.get().clearRulers();
            screen.clearPendingRulerStart();
            screen.showToast(count > 0 ? "Cleared " + count + " scale guide(s)" : "No scale guides to clear");
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        });
        addMenuWidget(editMenuWidgets, clearScaleGuidesBtn);
        clearAngleGuidesBtn = screen.gui().createButton("Clear Angle Guides", 0, 0, editW, menuItemH, b -> {
            int count = MeasureGuideStore.get().clearProtractors();
            screen.clearPendingProtractors();
            screen.showToast(count > 0 ? "Cleared " + count + " angle guide(s)" : "No angle guides to clear");
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        });
        addMenuWidget(editMenuWidgets, clearAngleGuidesBtn);
        clearAllGuidesBtn = screen.gui().createButton("Clear All Guides", 0, 0, editW, menuItemH, b -> {
            MeasureGuideStore.get().clearAll();
            screen.resetPendingGuidePlacement();
            screen.showToast("Cleared all placed scales & protractors");
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        });
        addMenuWidget(editMenuWidgets, clearAllGuidesBtn);

        // View dropdown
        addMenuWidget(viewMenuWidgets, screen.gui().createButton("Center on Player", 0, 0, viewW, menuItemH, b -> {
            screen.centerOnPlayer();
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }));
        addMenuWidget(viewMenuWidgets, screen.gui().createButton("Fit to Graph", 0, 0, viewW, menuItemH, b -> {
            screen.fitViewToGraph();
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
        }));

        viewRotButton = screen.gui().createButton("Orient: " + screen.camera().orientationLabel(), 0, 0, viewW, menuItemH, b -> {
            screen.camera().rotateQuarterTurn(screen.gui().getGameDirectory());
            b.setMessage("Orient: " + screen.camera().orientationLabel());
            screen.showToast("Map orientation: " + screen.camera().orientationLabel() + " (saved)");
        });
        addMenuWidget(viewMenuWidgets, viewRotButton);

        mapModeBtn = screen.gui().createButton("Map: " + MapRegionCache.get().getViewMode().label, 0, 0, viewW, menuItemH, b -> screen.cycleMapViewMode());
        addMenuWidget(viewMenuWidgets, mapModeBtn);
        dimsButton = screen.gui().createButton(screen.dimsLabel(), 0, 0, viewW, menuItemH, b -> {
            screen.toggleDimensions();
            b.setMessage(screen.dimsLabel());
        });
        addMenuWidget(viewMenuWidgets, dimsButton);
        uiScaleButton = screen.gui().createButton(screen.uiScaleMenuLabel(), 0, 0, viewW, menuItemH, b -> screen.cycleStudioGuiScale());
        addMenuWidget(viewMenuWidgets, uiScaleButton);

        // Snap dropdown
        gridButton = screen.gui().createButton(screen.gridLabel(), 0, 0, snapW, menuItemH, b -> screen.cycleGridStep());
        addMenuWidget(snapMenuWidgets, gridButton);
        flatYButton = screen.gui().createButton(screen.elevationModeLabel(), 0, 0, snapW, menuItemH, b -> screen.cycleElevationMode());
        addMenuWidget(snapMenuWidgets, flatYButton);

        // Track dropdown
        gradeButton = screen.gui().createButton(screen.gradeLabel(), 0, 0, trackW, menuItemH, b -> {
            TrackGraphSession.GradeMode next = TrackGraphSession.get().cycleGradeMode();
            b.setMessage(screen.gradeLabel());
            String hint;
            switch (next) {
                case OFF: hint = "Terrain Grading: OFF"; break;
                case SLOPE_1_1: hint = "Terrain Grading: 1:1 (45° Slopes & Valleys)"; break;
                case SLOPE_1_2: hint = "Terrain Grading: 1:2 (Gentle Slopes & Valleys)"; break;
                default: hint = ""; break;
            }
            screen.showToast(hint);
        });
        addMenuWidget(trackMenuWidgets, gradeButton);
        styleBtn = screen.gui().createButton("Track Style... (B)", 0, 0, trackW, menuItemH, b -> {
            setOpenMenu(TrackMapScreen.TopMenu.NONE, screenWidth, topBarH);
            screen.gui().setScreen(new TrackSettingsScreen(screen, screen.gui(), screen.rail()));
        });
        addMenuWidget(trackMenuWidgets, styleBtn);

        setOpenMenu(openTopMenu, screenWidth, topBarH);
    }

    private void addMenuWidget(List<IButton> list, IButton btn) {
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

        for (IButton b : editMenuWidgets) {
            b.setVisible(isEdit);
            b.setActive(isEdit);
        }
        syncDropdownState(session);
        for (IButton b : viewMenuWidgets) {
            b.setVisible(isView);
            b.setActive(isView);
        }
        for (IButton b : snapMenuWidgets) {
            b.setVisible(isSnap);
            b.setActive(isSnap);
        }
        for (IButton b : trackMenuWidgets) {
            b.setVisible(isTrack);
            b.setActive(isTrack);
        }

        if (editMenuBtn != null) editMenuBtn.setMessage(isEdit ? "Edit ▴" : "Edit ▾");
        if (viewMenuBtn != null) viewMenuBtn.setMessage(isView ? "View ▴" : "View ▾");
        if (snapMenuBtn != null) snapMenuBtn.setMessage(isSnap ? "Snap ▴" : "Snap ▾");
        if (trackMenuBtn != null) trackMenuBtn.setMessage(isTrack ? "Track ▴" : "Track ▾");

        List<IButton> activeList;
        switch (target) {
            case EDIT: activeList = editMenuWidgets; break;
            case VIEW: activeList = viewMenuWidgets; break;
            case SNAP: activeList = snapMenuWidgets; break;
            case TRACK: activeList = trackMenuWidgets; break;
            case NONE:
            default: activeList = Collections.emptyList(); break;
        }
        IButton trigger;
        switch (target) {
            case EDIT: trigger = editMenuBtn; break;
            case VIEW: trigger = viewMenuBtn; break;
            case SNAP: trigger = snapMenuBtn; break;
            case TRACK: trigger = trackMenuBtn; break;
            case NONE:
            default: trigger = null; break;
        }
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
        if (undoBtn != null) undoBtn.setActive(isEditMenuOpen && session.canUndo());
        if (redoBtn != null) redoBtn.setActive(isEditMenuOpen && session.canRedo());
        if (delSelGuideBtn != null) delSelGuideBtn.setActive(isEditMenuOpen && guideStore.hasSelection());
        if (clearScaleGuidesBtn != null) clearScaleGuidesBtn.setActive(isEditMenuOpen && guideStore.hasRulers());
        if (clearAngleGuidesBtn != null) clearAngleGuidesBtn.setActive(isEditMenuOpen && guideStore.hasProtractors());
        if (clearAllGuidesBtn != null) clearAllGuidesBtn.setActive(isEditMenuOpen && !guideStore.isEmpty());
    }

    public void renderTopBar(IGraphicsContext gg, IFont font, int screenWidth, int topBarH,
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

    public void renderDropdownPanel(IGraphicsContext gg, IFont font) {
        if (openTopMenu != TrackMapScreen.TopMenu.NONE) {
            StudioGuiChrome.drawMcPanel(gg, menuPopX0, menuPopY0, menuPopW, menuPopH);
            if (openTopMenu == TrackMapScreen.TopMenu.EDIT && editMenuDivY > 0) {
                StudioGuiChrome.drawMcDividerH(gg, menuPopX0 + 6, editMenuDivY, menuPopX0 + menuPopW - 6);
                gg.drawString(font, "GUIDES", menuPopX0 + 7, editMenuDivY + 5, 0xFFFFCC55, false);
            }
        }
    }
}
