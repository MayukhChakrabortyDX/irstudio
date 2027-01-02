package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.StudioGuiChrome;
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

public final class MultiNodeInspectorUi {
    private final TrackMapScreen screen;
    private final List<Button> widgets = new ArrayList<>();
    private Button pasteBtn;
    private EditBox multiYInput;

    private double lastMultiY = Double.NaN;
    private int lastMultiCount = -1;

    private int x0, y0, w, h;
    private int div1Y, sec1Y, div2Y, sec2Y;

    public MultiNodeInspectorUi(TrackMapScreen screen) {
        this.screen = screen;
    }

    public boolean isPointInside(double mx, double my) {
        return StudioGuiChrome.isInsideRect(mx, my, x0, y0, w, h);
    }

    public void invalidateY() {
        lastMultiY = Double.NaN;
        lastMultiCount = -1;
    }

    public void init(int screenWidth, int topBarH, int rulerSize, Font font) {
        widgets.clear();
        w = 224;
        h = 167;
        x0 = screenWidth - w - 8;
        y0 = topBarH + rulerSize + 8;
        int ih = 16;
        int mix = x0 + 8;
        div1Y = y0 + 29;
        sec1Y = y0 + 35;
        int miy1 = y0 + 47;
        int miy2 = y0 + 66;
        div2Y = y0 + 87;
        sec2Y = y0 + 93;
        int miy3 = y0 + 105;
        int miy4 = y0 + 124;
        int miy5 = y0 + 143;

        // Row 1: direct elevation Y field (levels all selected nodes, or +N / ~-N shifts) + ±1 + Surface (flush 208px)
        multiYInput = new EditBox(font, mix + 34, miy1, 48, ih, Component.literal("Multi Y"));
        multiYInput.setMaxLength(10);
        multiYInput.setValue("64.0");
        multiYInput.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(multiYInput);
        addWidget(Button.builder(Component.literal("✓"), b -> applyYInput())
                .bounds(mix + 84, miy1, 18, ih).build());
        addWidget(Button.builder(Component.literal("-1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(-1.0))
                .bounds(mix + 104, miy1, 22, ih).build());
        addWidget(Button.builder(Component.literal("+1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(1.0))
                .bounds(mix + 128, miy1, 22, ih).build());
        addWidget(Button.builder(Component.literal("Surface"), b -> screen.snapSelectedToGround())
                .bounds(mix + 152, miy1, 56, ih).build());

        // Row 2: lock Y / snap all to surface (flush 208px)
        addWidget(Button.builder(Component.literal("Lock Y Here"), b -> {
            TrackGraphSession s = TrackGraphSession.get();
            double sumY = 0.0;
            int cnt = 0;
            for (int id : s.getSelectedNodeIds()) {
                TrackNode n = s.getNode(id);
                if (n != null) {
                    sumY += n.pos.y();
                    cnt++;
                }
            }
            if (cnt > 0) {
                double avgY = sumY / cnt;
                boolean shift = Screen.hasShiftDown();
                if (!shift) {
                    s.setSelectedNodeY(avgY);
                }
                screen.lockFixedYAt(avgY, shift);
            }
        }).bounds(mix, miy2, 102, ih).build());
        addWidget(Button.builder(Component.literal("All → Surf"), b -> screen.snapAllToSurface())
                .bounds(mix + 106, miy2, 102, ih).build());

        // Row 3: straighten / snap grid (flush 208px)
        addWidget(Button.builder(Component.literal("Straighten"), b -> screen.straightenSelectedWithToast())
                .bounds(mix, miy3, 102, ih).build());
        addWidget(Button.builder(Component.literal("Snap Grid"), b -> {
            double step = screen.gridStep() > 0.0 ? screen.gridStep() : 1.0;
            if (TrackGraphSession.get().snapSelectedToGrid(step)) {
                screen.showToast(String.format("Snapped selection to %.1fm grid", step));
            }
        }).bounds(mix + 106, miy3, 102, ih).build());

        // Row 4: copy / dup / rotate (flush 208px)
        addWidget(Button.builder(Component.literal("Copy"), b -> screen.copySelectionWithToast())
                .bounds(mix, miy4, 42, ih).build());
        addWidget(Button.builder(Component.literal("Dup"), b -> screen.duplicateSelectionWithToast())
                .bounds(mix + 44, miy4, 38, ih).build());
        addWidget(Button.builder(Component.literal("-15°"), b -> TrackGraphSession.get().rotateSelectedNode(-15f))
                .bounds(mix + 84, miy4, 40, ih).build());
        addWidget(Button.builder(Component.literal("+15°"), b -> TrackGraphSession.get().rotateSelectedNode(15f))
                .bounds(mix + 126, miy4, 40, ih).build());
        addWidget(Button.builder(Component.literal("90°"), b -> TrackGraphSession.get().rotateSelectedNode(90f))
                .bounds(mix + 168, miy4, 40, ih).build());

        // Row 5: paste / delete (flush 208px)
        pasteBtn = Button.builder(Component.literal("Paste"), b -> screen.pasteClipboardAt(false))
                .bounds(mix, miy5, 102, ih).build();
        addWidget(pasteBtn);
        addWidget(Button.builder(Component.literal("Delete"), b -> TrackGraphSession.get().deleteSelectedNode())
                .bounds(mix + 106, miy5, 102, ih).build());
    }

    private void addWidget(Button btn) {
        widgets.add(btn);
        screen.addUiWidget(btn);
    }

    public void unfocus() {
        if (multiYInput != null && multiYInput.isFocused()) multiYInput.setFocused(false);
    }

    public Boolean handleFocusedKey(int keyCode) {
        if (multiYInput != null && multiYInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyYInput();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                multiYInput.setFocused(false);
                lastMultiCount = -1;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        return null;
    }

    private void applyYInput() {
        if (multiYInput == null) {
            return;
        }
        String raw = multiYInput.getValue().trim();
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
                    lastMultiY = clamped;
                    multiYInput.setValue(String.format("%.1f", clamped));
                    screen.showToast(String.format("Leveled selection to Y %.1f", clamped));
                }
            }
        } catch (NumberFormatException e) {
            screen.showToast("Invalid Y (use 72, -10, +5, or ~-5)");
        } finally {
            multiYInput.setFocused(false);
            screen.invalidateSingleInspectorY();
            lastMultiCount = -1;
        }
    }

    public void sync(TrackGraphSession session, boolean multi) {
        for (Button btn : widgets) {
            btn.visible = multi;
            btn.active = multi;
        }
        if (pasteBtn != null) {
            pasteBtn.active = multi && session.hasClipboard();
        }
        if (multiYInput != null) {
            multiYInput.visible = multi;
            multiYInput.active = multi;
            multiYInput.setEditable(multi);
            if (multi) {
                int cnt = 0;
                double sumY = 0.0;
                for (int id : session.getSelectedNodeIds()) {
                    TrackNode n = session.getNode(id);
                    if (n != null) {
                        sumY += n.pos.y();
                        cnt++;
                    }
                }
                double avgY = cnt > 0 ? sumY / cnt : 64.0;
                if (!multiYInput.isFocused() && (cnt != lastMultiCount || Double.isNaN(lastMultiY) || Math.abs(avgY - lastMultiY) > 1e-3)) {
                    lastMultiCount = cnt;
                    lastMultiY = avgY;
                    multiYInput.setValue(String.format("%.1f", avgY));
                }
            } else {
                lastMultiCount = -1;
                lastMultiY = Double.NaN;
                multiYInput.setFocused(false);
            }
        }
    }

    public void renderCard(GuiGraphics gg, Font font, TrackGraphSession session) {
        StudioGuiChrome.drawMcPanel(gg, x0, y0, w, h);

        double insMinX = Double.POSITIVE_INFINITY, insMaxX = Double.NEGATIVE_INFINITY;
        double insMinZ = Double.POSITIVE_INFINITY, insMaxZ = Double.NEGATIVE_INFINITY;
        double avgY = 0.0;
        int cnt = 0;
        for (int id : session.getSelectedNodeIds()) {
            TrackNode n = session.getNode(id);
            if (n != null) {
                insMinX = Math.min(insMinX, n.pos.x());
                insMaxX = Math.max(insMaxX, n.pos.x());
                insMinZ = Math.min(insMinZ, n.pos.z());
                insMaxZ = Math.max(insMaxZ, n.pos.z());
                avgY += n.pos.y();
                cnt++;
            }
        }
        if (cnt > 0) avgY /= cnt;
        int internalEdges = session.countSelectedInternalEdges();
        String eLbl = internalEdges + " edges";
        gg.drawString(font, "STRUCTURE · " + cnt + "N", x0 + 8, y0 + 7, 0xFFFFCC55, false);
        gg.drawString(font, eLbl, x0 + w - 8 - font.width(eLbl), y0 + 7, 0xFFAAAAAA, false);
        gg.drawString(font, String.format("%.0f×%.0fm · Avg Y:%.1f", insMaxX - insMinX, insMaxZ - insMinZ, avgY),
                x0 + 8, y0 + 18, 0xFFD0D8E0, false);

        StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div1Y, x0 + w - 8);
        gg.drawString(font, "ELEVATION", x0 + 8, sec1Y, 0xFF55FFFF, false);
        String relHint = "+N / ~-N";
        gg.drawString(font, relHint, x0 + w - 8 - font.width(relHint), sec1Y, 0xFF888888, false);
        gg.drawString(font, "Elev", x0 + 8, y0 + 51, 0xFFD0D8E0, false);

        StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div2Y, x0 + w - 8);
        gg.drawString(font, "TRANSFORM & EDIT", x0 + 8, sec2Y, 0xFFFFCC55, false);
    }
}
