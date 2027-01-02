package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IButton;
import irstudio.core.adapters.gui.IEditBox;
import irstudio.core.adapters.gui.GuiKey;

import java.util.ArrayList;
import java.util.List;

public final class SingleNodeInspectorUi {
    private static final int COLOR_NODE_SWITCH = 0xFFFF40D9;

    private final TrackMapScreen screen;
    private final List<IButton> widgets = new ArrayList<>();
    private IButton smoothBtn;
    private IButton fitArcBtn;
    private IButton hApplyBtn;
    private IButton promoteBtn;
    private IEditBox yawInput;
    private IEditBox yInput;
    private IEditBox handleInput;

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

    public void init(int topBarH, int rulerSize, IFont font) {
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
        yawInput = screen.gui().createEditBox(font, ix + 34, iy1, 48, ih, "Yaw");
        yawInput.setMaxLength(10);
        yawInput.setValue("0.0");
        yawInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(yawInput);
        addWidget(screen.gui().createButton("✓", ix + 84, iy1, 18, ih, b -> applyYawInput()));
        addWidget(screen.gui().createButton("-5°", ix + 104, iy1, 25, ih, b -> TrackGraphSession.get().rotateSelectedNode(-5f)));
        addWidget(screen.gui().createButton("-1°", ix + 131, iy1, 24, ih, b -> TrackGraphSession.get().rotateSelectedNode(-1f)));
        addWidget(screen.gui().createButton("+1°", ix + 157, iy1, 24, ih, b -> TrackGraphSession.get().rotateSelectedNode(1f)));
        addWidget(screen.gui().createButton("+5°", ix + 183, iy1, 25, ih, b -> TrackGraphSession.get().rotateSelectedNode(5f)));

        // Row 2: direct elevation Y field (abs like 72 / -10, or relative like +5 / ~-3) + ±1 + Surface (flush 208px)
        yInput = screen.gui().createEditBox(font, ix + 34, iy2, 48, ih, "Y");
        yInput.setMaxLength(10);
        yInput.setValue("64.0");
        yInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(yInput);
        addWidget(screen.gui().createButton("✓", ix + 84, iy2, 18, ih, b -> applyYInput()));
        addWidget(screen.gui().createButton("-1", ix + 104, iy2, 22, ih, b -> TrackGraphSession.get().nudgeSelectedNodeY(-1.0)));
        addWidget(screen.gui().createButton("+1", ix + 128, iy2, 22, ih, b -> TrackGraphSession.get().nudgeSelectedNodeY(1.0)));
        addWidget(screen.gui().createButton("Surface", ix + 152, iy2, 56, ih, b -> screen.snapSelectedToGround()));

        // Row 3: direct handle length H field + Smooth + Fit Arc (flush 208px)
        handleInput = screen.gui().createEditBox(font, ix + 34, iy3, 48, ih, "Handle");
        handleInput.setMaxLength(8);
        handleInput.setValue("");
        handleInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(handleInput);
        hApplyBtn = screen.gui().createButton("✓", ix + 84, iy3, 18, ih, b -> applyHandleInput());
        addWidget(hApplyBtn);
        smoothBtn = screen.gui().createButton("Smooth", ix + 104, iy3, 51, ih, b -> TrackGraphSession.get().smoothSelectedNode());
        addWidget(smoothBtn);
        fitArcBtn = screen.gui().createButton("Fit Arc", ix + 157, iy3, 51, ih, b -> {
            if (TrackGraphSession.get().fitArcToSelectedEdge()) {
                screen.showToast("Fitted constant-radius circular arc");
            }
        });
        addWidget(fitArcBtn);

        // Row 4: angle & grid snaps (flush 208px)
        addWidget(screen.gui().createButton("Snap 15°", ix, iy4, 68, ih, b -> TrackGraphSession.get().snapSelectedNodeYaw(15f)));
        addWidget(screen.gui().createButton("Snap 45°", ix + 70, iy4, 68, ih, b -> TrackGraphSession.get().snapSelectedNodeYaw(45f)));
        addWidget(screen.gui().createButton("Snap Grid", ix + 140, iy4, 68, ih, b -> {
            double step = screen.gridStep() > 0.0 ? screen.gridStep() : 1.0;
            if (TrackGraphSession.get().snapSelectedToGrid(step)) {
                screen.showToast(String.format("Snapped node to %.1fm grid", step));
            }
        }));

        // Row 5: switch / lock Y (flush 208px)
        promoteBtn = screen.gui().createButton("+Switch", ix, iy5, 102, ih, b -> TrackGraphSession.get().promoteSelectedNodeToSwitch());
        addWidget(promoteBtn);
        addWidget(screen.gui().createButton("Lock Y Here", ix + 106, iy5, 102, ih, b -> {
            TrackNode sel = TrackGraphSession.get().getNode(TrackGraphSession.get().getSelectedNodeId());
            if (sel != null) {
                screen.lockFixedYAt(sel.pos.y(), screen.gui().hasShiftDown());
            }
        }));

        // Row 6: snap all / delete (flush 208px)
        addWidget(screen.gui().createButton("All → Surf", ix, iy6, 102, ih, b -> screen.snapAllToSurface()));
        addWidget(screen.gui().createButton("Delete", ix + 106, iy6, 102, ih, b -> TrackGraphSession.get().deleteSelectedNode()));
    }

    private void addWidget(IButton btn) {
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
            if (keyCode == GuiKey.KEY_ENTER || keyCode == GuiKey.KEY_KP_ENTER) {
                applyYawInput();
                return Boolean.TRUE;
            }
            if (keyCode == GuiKey.KEY_ESCAPE) {
                yawInput.setFocused(false);
                lastNodeId = -1;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        if (yInput != null && yInput.isFocused()) {
            if (keyCode == GuiKey.KEY_ENTER || keyCode == GuiKey.KEY_KP_ENTER) {
                applyYInput();
                return Boolean.TRUE;
            }
            if (keyCode == GuiKey.KEY_ESCAPE) {
                yInput.setFocused(false);
                lastNodeId = -1;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        if (handleInput != null && handleInput.isFocused()) {
            if (keyCode == GuiKey.KEY_ENTER || keyCode == GuiKey.KEY_KP_ENTER) {
                applyHandleInput();
                return Boolean.TRUE;
            }
            if (keyCode == GuiKey.KEY_ESCAPE) {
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
        for (IButton btn : widgets) {
            btn.setVisible(single);
            btn.setActive(single);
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
            if (smoothBtn != null) smoothBtn.setActive((deg == 2));
            if (fitArcBtn != null) fitArcBtn.setActive(hasCustom);
            if (hApplyBtn != null) hApplyBtn.setActive(hasCurve);
            if (promoteBtn != null) promoteBtn.setActive((sel.kind != TrackNode.NodeKind.SWITCH_ROOT && deg >= 2));
            boolean nodeChanged = (sel.id != lastNodeId);
            if (yawInput != null) {
                yawInput.setVisible(true);
                yawInput.setActive(true);
                yawInput.setEditable(true);
                if (!yawInput.isFocused() && (nodeChanged || Float.isNaN(lastYaw) || Math.abs(sel.yaw - lastYaw) > 1e-3f)) {
                    lastYaw = sel.yaw;
                    yawInput.setValue(String.format("%.1f", sel.yaw));
                }
            }
            if (yInput != null) {
                yInput.setVisible(true);
                yInput.setActive(true);
                yInput.setEditable(true);
                if (!yInput.isFocused() && (nodeChanged || Double.isNaN(lastY) || Math.abs(sel.pos.y() - lastY) > 1e-3)) {
                    lastY = sel.pos.y();
                    yInput.setValue(String.format("%.1f", sel.pos.y()));
                }
            }
            if (handleInput != null) {
                handleInput.setVisible(true);
                handleInput.setActive(hasCurve);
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
                yawInput.setVisible(false);
                yawInput.setActive(false);
                yawInput.setEditable(false);
                yawInput.setFocused(false);
            }
            if (yInput != null) {
                yInput.setVisible(false);
                yInput.setActive(false);
                yInput.setEditable(false);
                yInput.setFocused(false);
            }
            if (handleInput != null) {
                handleInput.setVisible(false);
                handleInput.setActive(false);
                handleInput.setEditable(false);
                handleInput.setFocused(false);
            }
        }
    }

    public void renderCard(IGraphicsContext gg, IFont font, TrackGraphSession session, TrackNode inspNode) {
        StudioGuiChrome.drawMcPanel(gg, x0, y0, w, h);
        String kindStr;
        switch (inspNode.kind) {
            case SWITCH_ROOT: kindStr = "SWITCH"; break;
            case WAYPOINT: kindStr = "WAYPOINT"; break;
            case ENDPOINT: kindStr = "ENDPOINT"; break;
            default: kindStr = ""; break;
        }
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
