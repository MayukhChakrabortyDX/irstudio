package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class SingleNodeInspectorUi {
    private static final int COLOR_NODE_SWITCH = 0xFFFF40D9;

    private final TrackMapScreen screen;
    private final List<Button> widgets = new ArrayList<>();
    private Button smoothBtn;
    private Button fitArcBtn;
    private Button hApplyBtn;
    private Button promoteBtn;
    private EditBox yawInput;
    private EditBox yInput;
    private EditBox handleInput;

    private int lastNodeId = -1;
    private float lastYaw = Float.NaN;
    private double lastY = Double.NaN;
    private double lastHandle = Double.NaN;

    private int x0, y0, w, h;
    private int div1Y, sec1Y, div2Y, sec2Y;

    public SingleNodeInspectorUi(TrackMapScreen screen) {
        this.screen = screen;
    }

    public int rightEdge() {
        return x0 + w;
    }

    public boolean isPointInside(double mx, double my) {
        return StudioGuiChrome.isInsideRect(mx, my, x0, y0, w, h);
    }

    public void invalidateY() {
        lastY = Double.NaN;
        lastNodeId = -1;
    }

    public void init(int topBarH, int rulerSize, Font font) {
        widgets.clear();
        w = 224;
        h = 186;
        x0 = rulerSize + 8;
        y0 = topBarH + rulerSize + 8;
        int ih = 16;
        int ix = x0 + 8;
        div1Y = y0 + 29;
        sec1Y = y0 + 35;
        int iy1 = y0 + 47;
        int iy2 = y0 + 66;
        int iy3 = y0 + 85;
        div2Y = y0 + 106;
        sec2Y = y0 + 112;
        int iy4 = y0 + 124;
        int iy5 = y0 + 143;
        int iy6 = y0 + 162;

        // Row 1: exact Yaw field + quick nudges (flush 208px)
        yawInput = new EditBox(font, ix + 34, iy1, 48, ih, Component.literal("Yaw"));
        yawInput.setMaxLength(10);
        yawInput.setValue("0.0");
        yawInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(yawInput);
        addWidget(Button.builder(Component.literal("✓"), b -> applyYawInput())
                .bounds(ix + 84, iy1, 18, ih).build());
        addWidget(Button.builder(Component.literal("-5°"), b -> TrackGraphSession.get().rotateSelectedNode(-5f))
                .bounds(ix + 104, iy1, 25, ih).build());
        addWidget(Button.builder(Component.literal("-1°"), b -> TrackGraphSession.get().rotateSelectedNode(-1f))
                .bounds(ix + 131, iy1, 24, ih).build());
        addWidget(Button.builder(Component.literal("+1°"), b -> TrackGraphSession.get().rotateSelectedNode(1f))
                .bounds(ix + 157, iy1, 24, ih).build());
        addWidget(Button.builder(Component.literal("+5°"), b -> TrackGraphSession.get().rotateSelectedNode(5f))
                .bounds(ix + 183, iy1, 25, ih).build());

        // Row 2: direct elevation Y field (abs like 72 / -10, or relative like +5 / ~-3) + ±1 + Surface (flush 208px)
        yInput = new EditBox(font, ix + 34, iy2, 48, ih, Component.literal("Y"));
        yInput.setMaxLength(10);
        yInput.setValue("64.0");
        yInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(yInput);
        addWidget(Button.builder(Component.literal("✓"), b -> applyYInput())
                .bounds(ix + 84, iy2, 18, ih).build());
        addWidget(Button.builder(Component.literal("-1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(-1.0))
                .bounds(ix + 104, iy2, 22, ih).build());
        addWidget(Button.builder(Component.literal("+1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(1.0))
                .bounds(ix + 128, iy2, 22, ih).build());
        addWidget(Button.builder(Component.literal("Surface"), b -> screen.snapSelectedToGround())
                .bounds(ix + 152, iy2, 56, ih).build());

        // Row 3: direct handle length H field + Smooth + Fit Arc (flush 208px)
        handleInput = new EditBox(font, ix + 34, iy3, 48, ih, Component.literal("Handle"));
        handleInput.setMaxLength(8);
        handleInput.setValue("");
        handleInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(handleInput);
        hApplyBtn = Button.builder(Component.literal("✓"), b -> applyHandleInput())
                .bounds(ix + 84, iy3, 18, ih).build();
        addWidget(hApplyBtn);
        smoothBtn = Button.builder(Component.literal("Smooth"), b -> TrackGraphSession.get().smoothSelectedNode())
                .bounds(ix + 104, iy3, 51, ih).build();
        addWidget(smoothBtn);
        fitArcBtn = Button.builder(Component.literal("Fit Arc"), b -> {
            if (TrackGraphSession.get().fitArcToSelectedEdge()) {
                screen.showToast("Fitted constant-radius circular arc");
            }
        }).bounds(ix + 157, iy3, 51, ih).build();
        addWidget(fitArcBtn);

        // Row 4: angle & grid snaps (flush 208px)
        addWidget(Button.builder(Component.literal("Snap 15°"), b -> TrackGraphSession.get().snapSelectedNodeYaw(15f))
                .bounds(ix, iy4, 68, ih).build());
        addWidget(Button.builder(Component.literal("Snap 45°"), b -> TrackGraphSession.get().snapSelectedNodeYaw(45f))
                .bounds(ix + 70, iy4, 68, ih).build());
        addWidget(Button.builder(Component.literal("Snap Grid"), b -> {
            double step = screen.gridStep() > 0.0 ? screen.gridStep() : 1.0;
            if (TrackGraphSession.get().snapSelectedToGrid(step)) {
                screen.showToast(String.format("Snapped node to %.1fm grid", step));
            }
        }).bounds(ix + 140, iy4, 68, ih).build());

        // Row 5: switch / lock Y (flush 208px)
        promoteBtn = Button.builder(Component.literal("+Switch"), b -> TrackGraphSession.get().promoteSelectedNodeToSwitch())
                .bounds(ix, iy5, 102, ih).build();
        addWidget(promoteBtn);
        addWidget(Button.builder(Component.literal("Lock Y Here"), b -> {
            TrackNode sel = TrackGraphSession.get().getNode(TrackGraphSession.get().getSelectedNodeId());
            if (sel != null) {
                screen.lockFixedYAt(sel.pos.y(), Screen.hasShiftDown());
            }
        }).bounds(ix + 106, iy5, 102, ih).build());

        // Row 6: snap all / delete (flush 208px)
        addWidget(Button.builder(Component.literal("All → Surf"), b -> screen.snapAllToSurface())
                .bounds(ix, iy6, 102, ih).build());
        addWidget(Button.builder(Component.literal("Delete"), b -> TrackGraphSession.get().deleteSelectedNode())
                .bounds(ix + 106, iy6, 102, ih).build());
    }

    private void addWidget(Button btn) {
        widgets.add(btn);
        screen.addUiWidget(btn);
    }

    public void unfocus() {
        if (yawInput != null && yawInput.isFocused()) yawInput.setFocused(false);
        if (yInput != null && yInput.isFocused()) yInput.setFocused(false);
        if (handleInput != null && handleInput.isFocused()) handleInput.setFocused(false);
    }

    public Boolean handleFocusedKey(int keyCode) {
        if (yawInput != null && yawInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyYawInput();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                yawInput.setFocused(false);
                lastNodeId = -1;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        if (yInput != null && yInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyYInput();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                yInput.setFocused(false);
                lastNodeId = -1;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        if (handleInput != null && handleInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyHandleInput();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                handleInput.setFocused(false);
                lastNodeId = -1;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        return null;
    }

    private void applyYawInput() {
        if (yawInput == null) {
            return;
        }
        try {
            float parsed = Float.parseFloat(yawInput.getValue().trim());
            if (!Float.isFinite(parsed)) {
                screen.showToast("Invalid angle");
                return;
            }
            if (TrackGraphSession.get().setSelectedNodeYaw(parsed)) {
                float norm = TrackNode.normalizeYaw(parsed);
                lastYaw = norm;
                yawInput.setValue(String.format("%.1f", norm));
                screen.showToast(String.format("Node yaw set to %.1f°", norm));
            }
        } catch (NumberFormatException e) {
            screen.showToast("Invalid angle");
        } finally {
            yawInput.setFocused(false);
        }
    }

    private void applyYInput() {
        if (yInput == null) {
            return;
        }
        String raw = yInput.getValue().trim();
        try {
            TrackGraphSession session = TrackGraphSession.get();
            if (raw.startsWith("~") || raw.startsWith("+")) {
                double delta = Double.parseDouble(raw.substring(1).trim());
                if (!Double.isFinite(delta)) {
                    screen.showToast("Invalid Y offset");
                    return;
                }
                if (session.nudgeSelectedNodeY(delta)) {
                    screen.showToast(String.format("Shifted Y by %+.1f", delta));
                }
            } else {
                double target = Double.parseDouble(raw);
                if (!Double.isFinite(target)) {
                    screen.showToast("Invalid Y elevation");
                    return;
                }
                double clamped = Math.max(-64.0, Math.min(320.0, target));
                if (session.setSelectedNodeY(clamped)) {
                    screen.onFixedYEdited(clamped);
                    lastY = clamped;
                    yInput.setValue(String.format("%.1f", clamped));
                    screen.showToast(String.format("Node Y set to %.1f", clamped));
                }
            }
        } catch (NumberFormatException e) {
            screen.showToast("Invalid Y (use 72, -10, +5, or ~-5)");
        } finally {
            yInput.setFocused(false);
            lastNodeId = -1;
            screen.invalidateMultiInspectorY();
        }
    }

    private void applyHandleInput() {
        if (handleInput == null) {
            return;
        }
        try {
            double len = Double.parseDouble(handleInput.getValue().trim());
            if (!Double.isFinite(len) || len < 1.0) {
                screen.showToast("Handle length must be >= 1");
                return;
            }
            if (TrackGraphSession.get().setSelectedHandleLength(len)) {
                double updated = TrackGraphSession.get().getSelectedHandleLength();
                lastHandle = updated;
                handleInput.setValue(String.format("%.1f", updated));
                screen.showToast(String.format("Handle length set to %.1fm", updated));
            }
        } catch (NumberFormatException e) {
            screen.showToast("Invalid handle length");
        } finally {
            handleInput.setFocused(false);
        }
    }

    public void sync(TrackGraphSession session, TrackNode sel, boolean single) {
        for (Button btn : widgets) {
            btn.visible = single;
            btn.active = single;
        }
        if (single && sel != null) {
            int deg = session.countEdgesForNode(sel.id);
            boolean hasCurve = false;
            boolean hasCustom = false;
            for (TrackEdge e : session.getEdges()) {
                if (e.nodeAId == sel.id || e.nodeBId == sel.id) {
                    if (e.kind != TrackEdge.EdgeKind.STRAIGHT) {
                        hasCurve = true;
                    }
                    if (e.kind == TrackEdge.EdgeKind.CUSTOM) {
                        hasCustom = true;
                    }
                }
            }
            if (smoothBtn != null) smoothBtn.active = (deg == 2);
            if (fitArcBtn != null) fitArcBtn.active = hasCustom;
            if (hApplyBtn != null) hApplyBtn.active = hasCurve;
            if (promoteBtn != null) promoteBtn.active = (sel.kind != TrackNode.NodeKind.SWITCH_ROOT && deg >= 2);
            boolean nodeChanged = (sel.id != lastNodeId);
            if (yawInput != null) {
                yawInput.visible = true;
                yawInput.active = true;
                yawInput.setEditable(true);
                if (!yawInput.isFocused() && (nodeChanged || Float.isNaN(lastYaw) || Math.abs(sel.yaw - lastYaw) > 1e-3f)) {
                    lastYaw = sel.yaw;
                    yawInput.setValue(String.format("%.1f", sel.yaw));
                }
            }
            if (yInput != null) {
                yInput.visible = true;
                yInput.active = true;
                yInput.setEditable(true);
                if (!yInput.isFocused() && (nodeChanged || Double.isNaN(lastY) || Math.abs(sel.pos.y() - lastY) > 1e-3)) {
                    lastY = sel.pos.y();
                    yInput.setValue(String.format("%.1f", sel.pos.y()));
                }
            }
            if (handleInput != null) {
                handleInput.visible = true;
                handleInput.active = hasCurve;
                handleInput.setEditable(hasCurve);
                if (!hasCurve) {
                    handleInput.setFocused(false);
                    if (nodeChanged || !Double.isNaN(lastHandle)) {
                        lastHandle = Double.NaN;
                        handleInput.setValue("—");
                    }
                } else {
                    double hLen = session.getSelectedHandleLength();
                    if (!handleInput.isFocused() && (nodeChanged || Double.isNaN(lastHandle) || Math.abs(hLen - lastHandle) > 0.05)) {
                        lastHandle = hLen;
                        handleInput.setValue(String.format("%.1f", hLen));
                    }
                }
            }
            lastNodeId = sel.id;
        } else {
            lastNodeId = -1;
            lastYaw = Float.NaN;
            lastY = Double.NaN;
            lastHandle = Double.NaN;
            if (yawInput != null) {
                yawInput.visible = false;
                yawInput.active = false;
                yawInput.setEditable(false);
                yawInput.setFocused(false);
            }
            if (yInput != null) {
                yInput.visible = false;
                yInput.active = false;
                yInput.setEditable(false);
                yInput.setFocused(false);
            }
            if (handleInput != null) {
                handleInput.visible = false;
                handleInput.active = false;
                handleInput.setEditable(false);
                handleInput.setFocused(false);
            }
        }
    }

    public void renderCard(GuiGraphics gg, Font font, TrackGraphSession session, TrackNode inspNode) {
        StudioGuiChrome.drawMcPanel(gg, x0, y0, w, h);
        String kindStr = switch (inspNode.kind) {
            case SWITCH_ROOT -> "SWITCH";
            case WAYPOINT -> "WAYPOINT";
            case ENDPOINT -> "ENDPOINT";
        };
        int kindCol = inspNode.kind == TrackNode.NodeKind.SWITCH_ROOT ? COLOR_NODE_SWITCH : 0xFF55FFFF;
        String eLbl = "Edges:" + session.countEdgesForNode(inspNode.id);
        gg.drawString(font, "NODE #" + inspNode.id + " · " + kindStr, x0 + 8, y0 + 7, kindCol, false);
        gg.drawString(font, eLbl, x0 + w - 8 - font.width(eLbl), y0 + 7, 0xFFAAAAAA, false);
        gg.drawString(font, String.format("XZ:%.0f,%.0f · Y:%.1f · Yaw:%.1f°",
                inspNode.pos.x(), inspNode.pos.z(), inspNode.pos.y(), inspNode.yaw),
                x0 + 8, y0 + 18, 0xFFD0D8E0, false);

        StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div1Y, x0 + w - 8);
        gg.drawString(font, "TRANSFORM", x0 + 8, sec1Y, 0xFF55FFFF, false);
        gg.drawString(font, "Yaw", x0 + 8, y0 + 51, 0xFFD0D8E0, false);
        gg.drawString(font, "Elev", x0 + 8, y0 + 70, 0xFFD0D8E0, false);
        gg.drawString(font, "Curve", x0 + 8, y0 + 89, 0xFFD0D8E0, false);

        StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div2Y, x0 + w - 8);
        gg.drawString(font, "SNAP & ACTIONS", x0 + 8, sec2Y, 0xFFFFCC55, false);
    }
}
