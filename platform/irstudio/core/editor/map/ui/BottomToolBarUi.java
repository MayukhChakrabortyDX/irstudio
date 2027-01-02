package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.render.TerrainGridRenderer;
import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IButton;

import java.util.ArrayList;
import java.util.List;

public final class BottomToolBarUi {
    private static final int COLOR_BAR = 0xE8242424;

    private final TrackMapScreen screen;
    private IButton selectBtn;
    private IButton penBtn;
    private IButton switchBtn;
    private IButton rulerBtn;
    private IButton protractorBtn;
    private IButton presetsBtn;

    private int bottomToolsX0;
    private final List<Integer> bottomBarDividers = new ArrayList<>();

    private final List<IButton> penModeWidgets = new ArrayList<>();
    private IButton penLineBtn;
    private IButton penArcBtn;
    private IButton penCurveBtn;
    private IButton penSCurveBtn;
    private IButton penSingleBtn;
    private int penBarX0, penBarY0, penBarW, penBarH;
    private int penBarDivX = -1;

    private final List<IButton> angleModeWidgets = new ArrayList<>();
    private IButton angleCenterBtn;
    private IButton angleEdgeBtn;
    private int angleBarX0, angleBarY0, angleBarW, angleBarH;

    public BottomToolBarUi(TrackMapScreen screen) {
        this.screen = screen;
    }

    public boolean isPointInsidePenBar(double mx, double my, boolean visible) {
        return visible && StudioGuiChrome.isInsideRect(mx, my, penBarX0, penBarY0, penBarW, penBarH);
    }

    public boolean isPointInsideAngleBar(double mx, double my, boolean visible) {
        return visible && StudioGuiChrome.isInsideRect(mx, my, angleBarX0, angleBarY0, angleBarW, angleBarH);
    }

    public void setPresetsButtonOpen(boolean open) {
        if (presetsBtn != null) {
            presetsBtn.setMessage(open ? "Presets ▴" : "Presets ▾");
        }
    }

    public void init(int screenWidth, int screenHeight, int bottomBarH, IFont font, boolean presetsOpen) {
        bottomBarDividers.clear();
        penModeWidgets.clear();
        angleModeWidgets.clear();

        int h = 18;
        int wSelect = StudioGuiChrome.fitBtnW(font, 54, "[V] Select", "V Select");
        int wPen = StudioGuiChrome.fitBtnW(font, 42, "[P] Pen", "P Pen");
        int wSwitch = StudioGuiChrome.fitBtnW(font, 54, "[S] Switch", "S Switch");
        int wRuler = StudioGuiChrome.fitBtnW(font, 48, "[T] Scale", "T Scale");
        int wProt = StudioGuiChrome.fitBtnW(font, 50, "[O] Angle", "O Angle");
        int wParallel = StudioGuiChrome.fitBtnW(font, 54, "+Parallel");
        int wPresets = StudioGuiChrome.fitBtnW(font, 58, "Presets ▴", "Presets ▾");

        int botGap = 2;
        int botDiv = 8;
        int toolsW = wSelect + botGap + wPen + botGap + wSwitch + botDiv + wRuler + botGap + wProt;
        int actionsW = wParallel + botDiv + wPresets;
        if (toolsW + actionsW + 18 > screenWidth) {
            botGap = 1;
            botDiv = 4;
            toolsW = wSelect + botGap + wPen + botGap + wSwitch + botDiv + wRuler + botGap + wProt;
            actionsW = wParallel + botDiv + wPresets;
        }
        int botDivOff = botDiv >= 8 ? 3 : 1;
        int by = screenHeight - bottomBarH + 4;

        int actionsX = screenWidth - actionsW - 6;
        int toolsX = Math.max(6, Math.min(actionsX - toolsW - 8, (screenWidth - toolsW) / 2));
        bottomToolsX0 = toolsX;

        int btx = toolsX;
        selectBtn = screen.gui().createButton("[V] Select", btx, by, wSelect, h, b -> screen.setToolMode(TrackMapScreen.ToolMode.SELECT));
        screen.addUiWidget(selectBtn);
        btx += wSelect + botGap;

        penBtn = screen.gui().createButton("P Pen", btx, by, wPen, h, b -> screen.setToolMode(TrackMapScreen.ToolMode.PEN));
        screen.addUiWidget(penBtn);
        btx += wPen + botGap;

        switchBtn = screen.gui().createButton("S Switch", btx, by, wSwitch, h, b -> screen.setToolMode(TrackMapScreen.ToolMode.SWITCH));
        screen.addUiWidget(switchBtn);
        btx += wSwitch;
        bottomBarDividers.add(btx + botDivOff);
        btx += botDiv;

        rulerBtn = screen.gui().createButton("T Scale", btx, by, wRuler, h, b -> screen.setToolMode(TrackMapScreen.ToolMode.RULER));
        screen.addUiWidget(rulerBtn);
        btx += wRuler + botGap;

        protractorBtn = screen.gui().createButton("O Angle", btx, by, wProt, h, b -> screen.setToolMode(TrackMapScreen.ToolMode.PROTRACTOR));
        screen.addUiWidget(protractorBtn);

        int bax = actionsX;
        screen.addUiWidget(screen.gui().createButton("+Parallel", bax, by, wParallel, h, b -> TrackGraphSession.get().duplicateSelectedParallel(5.0)));
        bax += wParallel;
        bottomBarDividers.add(bax + botDivOff);
        bax += botDiv;

        presetsBtn = screen.gui().createButton(presetsOpen ? "Presets ▴" : "Presets ▾", bax, by, wPresets, h, b -> screen.togglePresets());
        screen.addUiWidget(presetsBtn);

        // Floating Pen track-type sub-bar
        int ph = 16;
        int wP1 = StudioGuiChrome.fitBtnW(font, 44, "[1 Line]", "1 Line");
        int wP2 = StudioGuiChrome.fitBtnW(font, 42, "[2 Arc]", "2 Arc");
        int wP3 = StudioGuiChrome.fitBtnW(font, 52, "[3 Curve]", "3 Curve");
        int wP4 = StudioGuiChrome.fitBtnW(font, 62, "[4 S-Curve]", "4 S-Curve");
        int wPSingle = StudioGuiChrome.fitBtnW(font, 52, "[5 Single]", "5 Chain");
        penBarW = 4 + wP1 + 2 + wP2 + 2 + wP3 + 2 + wP4 + 8 + wPSingle + 4;
        penBarH = 22;
        penBarX0 = Math.max(4, Math.min(screenWidth - penBarW - 4, toolsX + (toolsW - penBarW) / 2));
        penBarY0 = screenHeight - bottomBarH - penBarH - 4;
        int pbx = penBarX0 + 4;
        int pby = penBarY0 + 3;

        penLineBtn = screen.gui().createButton("1 Line", pbx, pby, wP1, ph, b -> screen.setPenMode(TrackMapScreen.PenMode.STRAIGHT));
        screen.addUiWidget(penLineBtn);
        penModeWidgets.add(penLineBtn);
        pbx += wP1 + 2;

        penArcBtn = screen.gui().createButton("2 Arc", pbx, pby, wP2, ph, b -> screen.setPenMode(TrackMapScreen.PenMode.ARC));
        screen.addUiWidget(penArcBtn);
        penModeWidgets.add(penArcBtn);
        pbx += wP2 + 2;

        penCurveBtn = screen.gui().createButton("3 Curve", pbx, pby, wP3, ph, b -> screen.setPenMode(TrackMapScreen.PenMode.CURVE));
        screen.addUiWidget(penCurveBtn);
        penModeWidgets.add(penCurveBtn);
        pbx += wP3 + 2;

        penSCurveBtn = screen.gui().createButton("4 S-Curve", pbx, pby, wP4, ph, b -> screen.setPenMode(TrackMapScreen.PenMode.S_CURVE));
        screen.addUiWidget(penSCurveBtn);
        penModeWidgets.add(penSCurveBtn);
        pbx += wP4;
        penBarDivX = pbx + 3;
        pbx += 8;

        penSingleBtn = screen.gui().createButton("[5 Single]", pbx, pby, wPSingle, ph, b -> screen.togglePenSingleStructure());
        screen.addUiWidget(penSingleBtn);
        penModeWidgets.add(penSingleBtn);

        // Floating Angle mode sub-bar
        int wA1 = 68;
        int wA2 = 76;
        angleBarW = wA1 + wA2 + 10;
        angleBarH = 22;
        angleBarX0 = Math.max(4, Math.min(screenWidth - angleBarW - 4, toolsX + (toolsW - angleBarW) / 2));
        angleBarY0 = screenHeight - bottomBarH - angleBarH - 4;
        int abx = angleBarX0 + 4;
        int aby = angleBarY0 + 3;

        angleCenterBtn = screen.gui().createButton("1 Center", abx, aby, wA1, ph, b -> screen.setAngleMode(TrackMapScreen.AngleMode.CENTER));
        screen.addUiWidget(angleCenterBtn);
        angleModeWidgets.add(angleCenterBtn);
        abx += wA1 + 2;

        angleEdgeBtn = screen.gui().createButton("2 Edge Arc", abx, aby, wA2, ph, b -> screen.setAngleMode(TrackMapScreen.AngleMode.EDGE_ARC));
        screen.addUiWidget(angleEdgeBtn);
        angleModeWidgets.add(angleEdgeBtn);
    }

    public void updateToolLabels(TrackMapScreen.ToolMode toolMode) {
        if (selectBtn != null) {
            selectBtn.setMessage(toolMode == TrackMapScreen.ToolMode.SELECT ? "[V] Select" : "V Select");
        }
        if (penBtn != null) {
            penBtn.setMessage(toolMode == TrackMapScreen.ToolMode.PEN ? "[P] Pen" : "P Pen");
        }
        if (switchBtn != null) {
            switchBtn.setMessage(toolMode == TrackMapScreen.ToolMode.SWITCH ? "[S] Switch" : "S Switch");
        }
        if (rulerBtn != null) {
            rulerBtn.setMessage(toolMode == TrackMapScreen.ToolMode.RULER ? "[T] Scale" : "T Scale");
        }
        if (protractorBtn != null) {
            protractorBtn.setMessage(toolMode == TrackMapScreen.ToolMode.PROTRACTOR ? "[O] Angle" : "O Angle");
        }
    }

    public void syncPenModeWidgets(boolean visible, TrackMapScreen.PenMode penMode, boolean penSingleStructure) {
        for (IButton btn : penModeWidgets) {
            btn.setVisible(visible);
            btn.setActive(visible);
        }
        if (penLineBtn != null) {
            penLineBtn.setMessage(penMode == TrackMapScreen.PenMode.STRAIGHT ? "[1 Line]" : "1 Line");
        }
        if (penArcBtn != null) {
            penArcBtn.setMessage(penMode == TrackMapScreen.PenMode.ARC ? "[2 Arc]" : "2 Arc");
        }
        if (penCurveBtn != null) {
            penCurveBtn.setMessage(penMode == TrackMapScreen.PenMode.CURVE ? "[3 Curve]" : "3 Curve");
        }
        if (penSCurveBtn != null) {
            penSCurveBtn.setMessage(penMode == TrackMapScreen.PenMode.S_CURVE ? "[4 S-Curve]" : "4 S-Curve");
        }
        if (penSingleBtn != null) {
            penSingleBtn.setMessage(penSingleStructure ? "[5 Single]" : "5 Chain");
        }
    }

    public void syncAngleModeWidgets(boolean visible, TrackMapScreen.AngleMode angleMode) {
        for (IButton btn : angleModeWidgets) {
            btn.setVisible(visible);
            btn.setActive(visible);
        }
        if (angleCenterBtn != null) {
            angleCenterBtn.setMessage(angleMode == TrackMapScreen.AngleMode.CENTER ? "[1 Center]" : "1 Center");
        }
        if (angleEdgeBtn != null) {
            angleEdgeBtn.setMessage(angleMode == TrackMapScreen.AngleMode.EDGE_ARC ? "[2 Edge Arc]" : "2 Edge Arc");
        }
    }

    public void renderBottomBar(IGraphicsContext gg, IFont font, int screenWidth, int screenHeight, int bottomBarH,
                         boolean showDimensions, double gauge, TerrainGridRenderer terrainGridRenderer,
                         boolean penBarVisible, boolean angleBarVisible) {
        int botTop = screenHeight - bottomBarH;
        gg.fill(0, botTop, screenWidth, screenHeight, COLOR_BAR);
        gg.fill(0, botTop, screenWidth, botTop + 1, 0xFF000000);
        gg.fill(0, botTop + 1, screenWidth, botTop + 2, 0xFF4A4A4A);
        for (int dx : bottomBarDividers) {
            gg.fill(dx, botTop + 5, dx + 1, screenHeight - 5, 0xFF141414);
            gg.fill(dx + 1, botTop + 5, dx + 2, screenHeight - 5, 0xFF5E5E5E);
        }
        if (showDimensions) {
            terrainGridRenderer.drawScaleBar(gg, font, botTop, bottomToolsX0, gauge);
        }
        if (penBarVisible) {
            StudioGuiChrome.drawMcPanel(gg, penBarX0, penBarY0, penBarW, penBarH);
            if (penBarDivX > 0) {
                gg.fill(penBarDivX, penBarY0 + 4, penBarDivX + 1, penBarY0 + penBarH - 4, 0xFF141414);
                gg.fill(penBarDivX + 1, penBarY0 + 4, penBarDivX + 2, penBarY0 + penBarH - 4, 0xFF5E5E5E);
            }
        }
        if (angleBarVisible) {
            StudioGuiChrome.drawMcPanel(gg, angleBarX0, angleBarY0, angleBarW, angleBarH);
        }
    }
}
