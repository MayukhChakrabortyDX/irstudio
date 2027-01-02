package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.render.TerrainGridRenderer;
import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackGraphSession;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public final class BottomToolBarUi {
    private static final int COLOR_BAR = 0xE8242424;

    private final TrackMapScreen screen;
    private Button selectBtn;
    private Button penBtn;
    private Button switchBtn;
    private Button rulerBtn;
    private Button protractorBtn;
    private Button presetsBtn;

    private int bottomToolsX0;
    private final List<Integer> bottomBarDividers = new ArrayList<>();

    private final List<Button> penModeWidgets = new ArrayList<>();
    private Button penLineBtn;
    private Button penArcBtn;
    private Button penCurveBtn;
    private Button penSCurveBtn;
    private Button penSingleBtn;
    private int penBarX0, penBarY0, penBarW, penBarH;
    private int penBarDivX = -1;

    private final List<Button> angleModeWidgets = new ArrayList<>();
    private Button angleCenterBtn;
    private Button angleEdgeBtn;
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
            presetsBtn.setMessage(Component.literal(open ? "Presets ▴" : "Presets ▾"));
        }
    }

    public void init(int screenWidth, int screenHeight, int bottomBarH, Font font, boolean presetsOpen) {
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
        selectBtn = Button.builder(Component.literal("[V] Select"), b -> screen.setToolMode(TrackMapScreen.ToolMode.SELECT))
                .bounds(btx, by, wSelect, h).build();
        screen.addUiWidget(selectBtn);
        btx += wSelect + botGap;

        penBtn = Button.builder(Component.literal("P Pen"), b -> screen.setToolMode(TrackMapScreen.ToolMode.PEN))
                .bounds(btx, by, wPen, h).build();
        screen.addUiWidget(penBtn);
        btx += wPen + botGap;

        switchBtn = Button.builder(Component.literal("S Switch"), b -> screen.setToolMode(TrackMapScreen.ToolMode.SWITCH))
                .bounds(btx, by, wSwitch, h).build();
        screen.addUiWidget(switchBtn);
        btx += wSwitch;
        bottomBarDividers.add(btx + botDivOff);
        btx += botDiv;

        rulerBtn = Button.builder(Component.literal("T Scale"), b -> screen.setToolMode(TrackMapScreen.ToolMode.RULER))
                .bounds(btx, by, wRuler, h).build();
        screen.addUiWidget(rulerBtn);
        btx += wRuler + botGap;

        protractorBtn = Button.builder(Component.literal("O Angle"), b -> screen.setToolMode(TrackMapScreen.ToolMode.PROTRACTOR))
                .bounds(btx, by, wProt, h).build();
        screen.addUiWidget(protractorBtn);

        int bax = actionsX;
        screen.addUiWidget(Button.builder(Component.literal("+Parallel"), b -> TrackGraphSession.get().duplicateSelectedParallel(5.0))
                .bounds(bax, by, wParallel, h).build());
        bax += wParallel;
        bottomBarDividers.add(bax + botDivOff);
        bax += botDiv;

        presetsBtn = Button.builder(Component.literal(presetsOpen ? "Presets ▴" : "Presets ▾"), b -> screen.togglePresets())
                .bounds(bax, by, wPresets, h).build();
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

        penLineBtn = Button.builder(Component.literal("1 Line"), b -> screen.setPenMode(TrackMapScreen.PenMode.STRAIGHT))
                .bounds(pbx, pby, wP1, ph).build();
        screen.addUiWidget(penLineBtn);
        penModeWidgets.add(penLineBtn);
        pbx += wP1 + 2;

        penArcBtn = Button.builder(Component.literal("2 Arc"), b -> screen.setPenMode(TrackMapScreen.PenMode.ARC))
                .bounds(pbx, pby, wP2, ph).build();
        screen.addUiWidget(penArcBtn);
        penModeWidgets.add(penArcBtn);
        pbx += wP2 + 2;

        penCurveBtn = Button.builder(Component.literal("3 Curve"), b -> screen.setPenMode(TrackMapScreen.PenMode.CURVE))
                .bounds(pbx, pby, wP3, ph).build();
        screen.addUiWidget(penCurveBtn);
        penModeWidgets.add(penCurveBtn);
        pbx += wP3 + 2;

        penSCurveBtn = Button.builder(Component.literal("4 S-Curve"), b -> screen.setPenMode(TrackMapScreen.PenMode.S_CURVE))
                .bounds(pbx, pby, wP4, ph).build();
        screen.addUiWidget(penSCurveBtn);
        penModeWidgets.add(penSCurveBtn);
        pbx += wP4;
        penBarDivX = pbx + 3;
        pbx += 8;

        penSingleBtn = Button.builder(Component.literal("[5 Single]"), b -> screen.togglePenSingleStructure())
                .bounds(pbx, pby, wPSingle, ph).build();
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

        angleCenterBtn = Button.builder(Component.literal("1 Center"), b -> screen.setAngleMode(TrackMapScreen.AngleMode.CENTER))
                .bounds(abx, aby, wA1, ph).build();
        screen.addUiWidget(angleCenterBtn);
        angleModeWidgets.add(angleCenterBtn);
        abx += wA1 + 2;

        angleEdgeBtn = Button.builder(Component.literal("2 Edge Arc"), b -> screen.setAngleMode(TrackMapScreen.AngleMode.EDGE_ARC))
                .bounds(abx, aby, wA2, ph).build();
        screen.addUiWidget(angleEdgeBtn);
        angleModeWidgets.add(angleEdgeBtn);
    }

    public void updateToolLabels(TrackMapScreen.ToolMode toolMode) {
        if (selectBtn != null) {
            selectBtn.setMessage(Component.literal(toolMode == TrackMapScreen.ToolMode.SELECT ? "[V] Select" : "V Select"));
        }
        if (penBtn != null) {
            penBtn.setMessage(Component.literal(toolMode == TrackMapScreen.ToolMode.PEN ? "[P] Pen" : "P Pen"));
        }
        if (switchBtn != null) {
            switchBtn.setMessage(Component.literal(toolMode == TrackMapScreen.ToolMode.SWITCH ? "[S] Switch" : "S Switch"));
        }
        if (rulerBtn != null) {
            rulerBtn.setMessage(Component.literal(toolMode == TrackMapScreen.ToolMode.RULER ? "[T] Scale" : "T Scale"));
        }
        if (protractorBtn != null) {
            protractorBtn.setMessage(Component.literal(toolMode == TrackMapScreen.ToolMode.PROTRACTOR ? "[O] Angle" : "O Angle"));
        }
    }

    public void syncPenModeWidgets(boolean visible, TrackMapScreen.PenMode penMode, boolean penSingleStructure) {
        for (Button btn : penModeWidgets) {
            btn.visible = visible;
            btn.active = visible;
        }
        if (penLineBtn != null) {
            penLineBtn.setMessage(Component.literal(penMode == TrackMapScreen.PenMode.STRAIGHT ? "[1 Line]" : "1 Line"));
        }
        if (penArcBtn != null) {
            penArcBtn.setMessage(Component.literal(penMode == TrackMapScreen.PenMode.ARC ? "[2 Arc]" : "2 Arc"));
        }
        if (penCurveBtn != null) {
            penCurveBtn.setMessage(Component.literal(penMode == TrackMapScreen.PenMode.CURVE ? "[3 Curve]" : "3 Curve"));
        }
        if (penSCurveBtn != null) {
            penSCurveBtn.setMessage(Component.literal(penMode == TrackMapScreen.PenMode.S_CURVE ? "[4 S-Curve]" : "4 S-Curve"));
        }
        if (penSingleBtn != null) {
            penSingleBtn.setMessage(Component.literal(penSingleStructure ? "[5 Single]" : "5 Chain"));
        }
    }

    public void syncAngleModeWidgets(boolean visible, TrackMapScreen.AngleMode angleMode) {
        for (Button btn : angleModeWidgets) {
            btn.visible = visible;
            btn.active = visible;
        }
        if (angleCenterBtn != null) {
            angleCenterBtn.setMessage(Component.literal(angleMode == TrackMapScreen.AngleMode.CENTER ? "[1 Center]" : "1 Center"));
        }
        if (angleEdgeBtn != null) {
            angleEdgeBtn.setMessage(Component.literal(angleMode == TrackMapScreen.AngleMode.EDGE_ARC ? "[2 Edge Arc]" : "2 Edge Arc"));
        }
    }

    public void renderBottomBar(GuiGraphics gg, Font font, int screenWidth, int screenHeight, int bottomBarH,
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
