package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackPresets;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class PresetsPopoverUi {
    private final TrackMapScreen screen;
    private boolean open = false;
    private int presetRadius = 16;
    private final List<Button> presetWidgets = new ArrayList<>();
    private EditBox radiusInput;
    private int popX0, popY0, popW, popH;
    private int popRLabelX, popRLabelY, popMUnitX, popDivY, popSec1Y, popSec2Y;

    public PresetsPopoverUi(TrackMapScreen screen) {
        this.screen = screen;
    }

    public boolean isOpen() {
        return open;
    }

    public boolean isPointInside(double mx, double my) {
        return open && StudioGuiChrome.isInsideRect(mx, my, popX0, popY0, popW, popH);
    }

    public void init(int screenWidth, int screenHeight, int bottomBarH, int btnH, Font font) {
        presetWidgets.clear();
        popW = 296;
        popH = 114;
        popX0 = Math.max(4, screenWidth - popW - 6);
        popY0 = screenHeight - bottomBarH - popH - 4;
        int popIx = popX0 + 8;

        // Section 1 Header: CURVES & ARCS  |  Radius: [-] [16] [+] m
        popSec1Y = popY0 + 10;
        int rCtrlY = popY0 + 6;
        int rCtrlH = 16;
        int rxEnd = popIx + 280;
        int mW = font.width("m");
        popMUnitX = rxEnd - mW;
        int rPlusX = popMUnitX - 2 - 16;
        int rBoxX = rPlusX - 2 - 36;
        int rMinusX = rBoxX - 2 - 16;
        int rLblW = font.width("Radius:");
        popRLabelX = rMinusX - 4 - rLblW;
        popRLabelY = rCtrlY + 4;

        addWidget(Button.builder(Component.literal("-"), b -> {
            int step = Screen.hasShiftDown() ? 20 : (presetRadius > 64 ? 16 : 4);
            presetRadius = Math.max(8, presetRadius - step);
            if (radiusInput != null) radiusInput.setValue(String.valueOf(presetRadius));
        }).bounds(rMinusX, rCtrlY, 16, rCtrlH).build());

        radiusInput = new EditBox(font, rBoxX, rCtrlY, 36, rCtrlH, Component.literal("Radius"));
        radiusInput.setMaxLength(4);
        radiusInput.setValue(String.valueOf(presetRadius));
        radiusInput.setTextColor(0xFFEAF2FA);
        radiusInput.setResponder(text -> {
            if (text == null || text.trim().isEmpty()) {
                return;
            }
            try {
                int parsed = Integer.parseInt(text.trim());
                if (parsed >= 8 && parsed <= 300) {
                    presetRadius = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        });
        screen.addUiWidget(radiusInput);

        addWidget(Button.builder(Component.literal("+"), b -> {
            int step = Screen.hasShiftDown() ? 20 : (presetRadius >= 64 ? 16 : 4);
            presetRadius = Math.min(300, presetRadius + step);
            if (radiusInput != null) radiusInput.setValue(String.valueOf(presetRadius));
        }).bounds(rPlusX, rCtrlY, 16, rCtrlH).build());

        // Row 1: Curves & Arcs (4 flush buttons across 280px)
        int py1 = popY0 + 25;
        int px = popIx;
        addWidget(Button.builder(Component.literal("Circle"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampCircle(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, presetRadius)) {
                screen.showToast("Added Circle — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(px, py1, 68, btnH).build());
        px += 70;

        addWidget(Button.builder(Component.literal("Ellipse"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampEllipse(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, presetRadius * 1.4, presetRadius * 0.85)) {
                screen.showToast("Added Ellipse — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(px, py1, 69, btnH).build());
        px += 71;

        addWidget(Button.builder(Component.literal("90° Arc"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampArc(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, presetRadius, 90.0)) {
                screen.showToast("Added 90° Arc — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(px, py1, 69, btnH).build());
        px += 71;

        addWidget(Button.builder(Component.literal("45° Arc"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampArc(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, presetRadius, 45.0)) {
                screen.showToast("Added 45° Arc — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(px, py1, 68, btnH).build());

        // Section 2 Header: JUNCTIONS & YARDS
        popDivY = popY0 + 48;
        popSec2Y = popY0 + 54;

        // Row 2: Crossovers (2 flush buttons across 280px)
        int py2 = popY0 + 66;
        addWidget(Button.builder(Component.literal("Single X-Over"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampSingleCrossover(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, 6.0, 28.0)) {
                screen.showToast("Added Single X-Over — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(popIx, py2, 138, btnH).build());

        addWidget(Button.builder(Component.literal("Double X-Over"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampDoubleCrossover(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, 6.0, 32.0)) {
                screen.showToast("Added Double X-Over — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(popIx + 142, py2, 138, btnH).build());

        // Row 3: Crossings & Yards (2 flush buttons across 280px)
        int py3 = popY0 + 88;
        addWidget(Button.builder(Component.literal("2-Track Cross"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampTwoTrackCrossing(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, 5.0, 24.0)) {
                screen.showToast("Added 2-Track Cross — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(popIx, py3, 138, btnH).build());

        addWidget(Button.builder(Component.literal("4-Track Ladder"), b -> {
            double cx = screen.snap(screen.camera().centerX());
            double cz = screen.snap(screen.camera().centerZ());
            if (TrackPresets.stampYardLadder(TrackGraphSession.get(), cx, screen.resolvePresetY(cx, cz), cz, 4, 5.0, 36.0)) {
                screen.showToast("Added 4-Track Ladder — drag to position");
            } else {
                screen.showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            screen.setSelectTool();
            setOpen(false);
        }).bounds(popIx + 142, py3, 138, btnH).build());

        setOpen(this.open);
    }

    private void addWidget(Button btn) {
        presetWidgets.add(btn);
        screen.addUiWidget(btn);
    }

    public void setOpen(boolean open) {
        this.open = open;
        for (Button btn : presetWidgets) {
            btn.visible = open;
            btn.active = open;
        }
        if (radiusInput != null) {
            radiusInput.visible = open;
            radiusInput.active = open;
            radiusInput.setEditable(open);
            if (!open) {
                radiusInput.setFocused(false);
            } else {
                radiusInput.setValue(String.valueOf(presetRadius));
            }
        }
        screen.onPresetsToggled(open);
    }

    public void unfocus() {
        if (radiusInput != null && radiusInput.isFocused()) {
            radiusInput.setFocused(false);
        }
    }

    public Boolean handleFocusedKey(int keyCode) {
        if (radiusInput != null && radiusInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyRadiusInput();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                radiusInput.setValue(String.valueOf(presetRadius));
                radiusInput.setFocused(false);
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        return null;
    }

    public void applyRadiusInput() {
        if (radiusInput == null) {
            return;
        }
        try {
            int parsed = Integer.parseInt(radiusInput.getValue().trim());
            presetRadius = Math.max(8, Math.min(300, parsed));
            radiusInput.setValue(String.valueOf(presetRadius));
            screen.showToast("Preset radius: " + presetRadius + "m");
        } catch (NumberFormatException e) {
            radiusInput.setValue(String.valueOf(presetRadius));
            screen.showToast("Invalid radius (8–300)");
        } finally {
            radiusInput.setFocused(false);
        }
    }

    public void renderCard(GuiGraphics gg, Font font) {
        if (!open) {
            return;
        }
        StudioGuiChrome.drawMcPanel(gg, popX0, popY0, popW, popH);
        gg.drawString(font, "CURVES & ARCS", popX0 + 8, popSec1Y, 0xFF55FFFF, false);
        gg.drawString(font, "Radius:", popRLabelX, popRLabelY, 0xFFD0D8E0, false);
        gg.drawString(font, "m", popMUnitX, popRLabelY, 0xFFAAAAAA, false);
        StudioGuiChrome.drawMcDividerH(gg, popX0 + 8, popDivY, popX0 + popW - 8);
        gg.drawString(font, "JUNCTIONS & YARDS", popX0 + 8, popSec2Y, 0xFFFFCC55, false);
    }
}
