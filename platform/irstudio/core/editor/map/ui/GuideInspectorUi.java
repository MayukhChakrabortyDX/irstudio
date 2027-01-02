package irstudio.core.editor.map.ui;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackNode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class GuideInspectorUi {
    private final TrackMapScreen screen;
    private final List<Button> widgets = new ArrayList<>();
    private EditBox val1Input;
    private EditBox val2Input;
    private Button nudge1A, nudge1B, nudge1C, nudge1D;
    private Button nudge2A, nudge2B, nudge2C;
    private Button lock1Btn;
    private Button lock2Btn;
    private Button deleteBtn;
    private int x0, y0, w, h;
    private int div1Y, sec1Y, div2Y, sec2Y;
    private int lastGuideKey = 0;
    private double lastVal1 = Double.NaN;
    private double lastVal2 = Double.NaN;

    public GuideInspectorUi(TrackMapScreen screen) {
        this.screen = screen;
    }

    public int topY() {
        return y0;
    }

    public boolean isVisible(boolean presetsOpen) {
        return MeasureGuideStore.get().hasSelection() && !presetsOpen;
    }

    public boolean isPointInside(double mx, double my, boolean presetsOpen) {
        return isVisible(presetsOpen) && StudioGuiChrome.isInsideRect(mx, my, x0, y0, w, h);
    }

    public void init(int screenWidth, int screenHeight, int bottomBarH, Font font) {
        widgets.clear();
        w = 224;
        h = 148;
        x0 = screenWidth - w - 8;
        y0 = screenHeight - bottomBarH - h - 6;
        int ih = 16;
        int gix = x0 + 8;
        div1Y = y0 + 29;
        sec1Y = y0 + 35;
        int giy1 = y0 + 47;
        int giy2 = y0 + 66;
        div2Y = y0 + 87;
        sec2Y = y0 + 93;
        int giy3 = y0 + 105;
        int giy4 = y0 + 124;

        // Row 1: Len (Scale) or Sweep (Angle) + ✓ + 4 nudges (flush 208px)
        val1Input = new EditBox(font, gix + 34, giy1, 48, ih, Component.literal("Guide1"));
        val1Input.setMaxLength(10);
        val1Input.setValue("0.0");
        val1Input.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(val1Input);
        addWidget(Button.builder(Component.literal("✓"), b -> applyVal1Input())
                .bounds(gix + 84, giy1, 18, ih).build());
        nudge1A = Button.builder(Component.literal("-5"), b -> adjustVal1(MeasureGuideStore.get().getSelectedRuler() != null ? -5.0 : -15.0))
                .bounds(gix + 104, giy1, 25, ih).build();
        addWidget(nudge1A);
        nudge1B = Button.builder(Component.literal("-1"), b -> adjustVal1(MeasureGuideStore.get().getSelectedRuler() != null ? -1.0 : -5.0))
                .bounds(gix + 131, giy1, 24, ih).build();
        addWidget(nudge1B);
        nudge1C = Button.builder(Component.literal("+1"), b -> adjustVal1(MeasureGuideStore.get().getSelectedRuler() != null ? 1.0 : 5.0))
                .bounds(gix + 157, giy1, 24, ih).build();
        addWidget(nudge1C);
        nudge1D = Button.builder(Component.literal("+5"), b -> adjustVal1(MeasureGuideStore.get().getSelectedRuler() != null ? 5.0 : 15.0))
                .bounds(gix + 183, giy1, 25, ih).build();
        addWidget(nudge1D);

        // Row 2: Angle (Scale) or Arm R (Angle) + ✓ + 3 buttons (flush 208px)
        val2Input = new EditBox(font, gix + 34, giy2, 48, ih, Component.literal("Guide2"));
        val2Input.setMaxLength(10);
        val2Input.setValue("0.0");
        val2Input.setTextColor(0xFFFFFFFF);
        screen.addUiWidget(val2Input);
        addWidget(Button.builder(Component.literal("✓"), b -> applyVal2Input())
                .bounds(gix + 84, giy2, 18, ih).build());
        nudge2A = Button.builder(Component.literal("-15°"), b -> adjustVal2(MeasureGuideStore.get().getSelectedRuler() != null ? -15.0 : -1.0))
                .bounds(gix + 104, giy2, 33, ih).build();
        addWidget(nudge2A);
        nudge2B = Button.builder(Component.literal("+15°"), b -> adjustVal2(MeasureGuideStore.get().getSelectedRuler() != null ? 15.0 : 1.0))
                .bounds(gix + 139, giy2, 33, ih).build();
        addWidget(nudge2B);
        nudge2C = Button.builder(Component.literal("Snap"), b -> {
            if (MeasureGuideStore.get().getSelectedRuler() != null) {
                snapBearing15();
            } else {
                adjustVal2(5.0);
            }
        }).bounds(gix + 174, giy2, 34, ih).build();
        addWidget(nudge2C);

        // Row 3: Lock A/B (Scale) or Lock Base/Ray (Angle) (flush 208px)
        lock1Btn = Button.builder(Component.literal("Lock A"), b -> toggleLock1())
                .bounds(gix, giy3, 102, ih).build();
        addWidget(lock1Btn);
        lock2Btn = Button.builder(Component.literal("Lock B"), b -> toggleLock2())
                .bounds(gix + 106, giy3, 102, ih).build();
        addWidget(lock2Btn);

        // Row 4: Snap Grid / Delete (flush 208px)
        addWidget(Button.builder(Component.literal("Snap Grid"), b -> snapToGrid())
                .bounds(gix, giy4, 102, ih).build());
        deleteBtn = Button.builder(Component.literal("Delete"), b -> {
            if (MeasureGuideStore.get().deleteSelected()) {
                screen.showToast("Removed selected guide");
            }
        }).bounds(gix + 106, giy4, 102, ih).build();
        addWidget(deleteBtn);
    }

    private void addWidget(Button btn) {
        widgets.add(btn);
        screen.addUiWidget(btn);
    }

    public void unfocus() {
        if (val1Input != null && val1Input.isFocused()) val1Input.setFocused(false);
        if (val2Input != null && val2Input.isFocused()) val2Input.setFocused(false);
    }

    public Boolean handleFocusedKey(int keyCode) {
        if (val1Input != null && val1Input.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyVal1Input();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                val1Input.setFocused(false);
                lastGuideKey = 0;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        if (val2Input != null && val2Input.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyVal2Input();
                return Boolean.TRUE;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                val2Input.setFocused(false);
                lastGuideKey = 0;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        return null;
    }

    private void applyVal1Input() {
        if (val1Input == null) {
            return;
        }
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        try {
            double val = Double.parseDouble(val1Input.getValue().trim());
            if (!Double.isFinite(val)) {
                screen.showToast("Invalid value");
                return;
            }
            if (selR != null) {
                if (!selR.setLengthXZ(val)) {
                    screen.showToast("Unlock A or B to resize");
                } else {
                    lastVal1 = selR.lengthXZ();
                    val1Input.setValue(String.format("%.1f", lastVal1));
                    screen.showToast(String.format("Scale length → %.1fm", lastVal1));
                }
            } else if (selP != null) {
                if (!selP.setSweepDeg(val)) {
                    screen.showToast("Unlock Base or Ray to change sweep");
                } else {
                    lastVal1 = selP.signedSweepDeg();
                    val1Input.setValue(String.format("%.1f", lastVal1));
                    screen.showToast(String.format("Angle sweep → %.1f°", lastVal1));
                }
            }
        } catch (NumberFormatException e) {
            screen.showToast("Invalid number");
        } finally {
            val1Input.setFocused(false);
        }
    }

    private void applyVal2Input() {
        if (val2Input == null) {
            return;
        }
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        try {
            double val = Double.parseDouble(val2Input.getValue().trim());
            if (!Double.isFinite(val)) {
                screen.showToast("Invalid value");
                return;
            }
            if (selR != null) {
                if (!selR.setBearingYaw((float) val)) {
                    screen.showToast("Unlock A or B to rotate");
                } else {
                    lastVal2 = selR.yawDeg();
                    val2Input.setValue(String.format("%.1f", lastVal2));
                    screen.showToast(String.format("Scale bearing → %.1f°", lastVal2));
                }
            } else if (selP != null) {
                selP.setRadius(val);
                lastVal2 = selP.radius;
                val2Input.setValue(String.format("%.1f", lastVal2));
                screen.showToast(String.format("Arm radius → %.1fm", lastVal2));
            }
        } catch (NumberFormatException e) {
            screen.showToast("Invalid number");
        } finally {
            val2Input.setFocused(false);
        }
    }

    private void adjustVal1(double delta) {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            if (!selR.setLengthXZ(selR.lengthXZ() + delta)) {
                screen.showToast("Unlock A or B to resize");
            } else {
                lastVal1 = Double.NaN;
            }
        } else if (selP != null) {
            if (!selP.setSweepDeg(selP.signedSweepDeg() + delta)) {
                screen.showToast("Unlock Base or Ray to change sweep");
            } else {
                lastVal1 = Double.NaN;
            }
        }
    }

    private void adjustVal2(double delta) {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            if (!selR.setBearingYaw((float) (selR.yawDeg() + delta))) {
                screen.showToast("Unlock A or B to rotate");
            } else {
                lastVal2 = Double.NaN;
            }
        } else if (selP != null) {
            selP.setRadius(selP.radius + delta);
            lastVal2 = Double.NaN;
        }
    }

    private void snapBearing15() {
        MeasureGuideStore.MeasureRuler selR = MeasureGuideStore.get().getSelectedRuler();
        if (selR == null) {
            return;
        }
        float snapped = (float) (Math.round(selR.yawDeg() / 15.0) * 15.0);
        if (!selR.setBearingYaw(snapped)) {
            screen.showToast("Unlock A or B to rotate");
        } else {
            lastVal2 = Double.NaN;
            screen.showToast(String.format("Snapped bearing → %.0f°", TrackNode.normalizeYaw(snapped)));
        }
    }

    private void toggleLock1() {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            selR.lockA = !selR.lockA;
            screen.showToast(selR.lockA ? "Scale endpoint A locked" : "Scale endpoint A unlocked");
        } else if (selP != null) {
            selP.lockBase = !selP.lockBase;
            screen.showToast(selP.edgeArc
                    ? (selP.lockBase ? "Arc start edge locked" : "Arc start edge unlocked")
                    : (selP.lockBase ? "Angle Base arm locked" : "Angle Base arm unlocked"));
        }
    }

    private void toggleLock2() {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            selR.lockB = !selR.lockB;
            screen.showToast(selR.lockB ? "Scale endpoint B locked" : "Scale endpoint B unlocked");
        } else if (selP != null) {
            selP.lockRay = !selP.lockRay;
            screen.showToast(selP.edgeArc
                    ? (selP.lockRay ? "Arc end locked" : "Arc end unlocked")
                    : (selP.lockRay ? "Angle Ray arm locked" : "Angle Ray arm unlocked"));
        }
    }

    private void snapToGrid() {
        double step = screen.gridStep() > 0.0 ? screen.gridStep() : 1.0;
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            if (selR.lockA && selR.lockB) {
                screen.showToast("Both endpoints are locked");
            } else if (selR.snapToGrid(step)) {
                lastVal1 = Double.NaN;
                lastVal2 = Double.NaN;
                screen.showToast(String.format("Snapped scale to %.1fm grid", step));
            } else {
                screen.showToast("Scale already on grid");
            }
        } else if (selP != null) {
            if (selP.snapToGrid(step)) {
                screen.showToast(String.format("Snapped center to %.1fm grid", step));
            } else {
                screen.showToast("Center already on grid");
            }
        }
    }

    public void sync(boolean showGuide) {
        for (Button btn : widgets) {
            btn.visible = showGuide;
            btn.active = showGuide;
        }
        if (showGuide) {
            MeasureGuideStore store = MeasureGuideStore.get();
            MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
            MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
            int key = 0;
            double v1 = Double.NaN;
            double v2 = Double.NaN;
            if (selR != null) {
                key = selR.id;
                v1 = selR.lengthXZ();
                v2 = selR.yawDeg();
                if (nudge1A != null) nudge1A.setMessage(Component.literal("-5"));
                if (nudge1B != null) nudge1B.setMessage(Component.literal("-1"));
                if (nudge1C != null) nudge1C.setMessage(Component.literal("+1"));
                if (nudge1D != null) nudge1D.setMessage(Component.literal("+5"));
                if (nudge2A != null) nudge2A.setMessage(Component.literal("-15°"));
                if (nudge2B != null) nudge2B.setMessage(Component.literal("+15°"));
                if (nudge2C != null) nudge2C.setMessage(Component.literal("Snap"));
                if (lock1Btn != null) lock1Btn.setMessage(Component.literal(selR.lockA ? "[A: LOCK]" : "Lock A"));
                if (lock2Btn != null) lock2Btn.setMessage(Component.literal(selR.lockB ? "[B: LOCK]" : "Lock B"));
            } else if (selP != null) {
                key = -selP.id;
                v1 = selP.signedSweepDeg();
                v2 = selP.radius;
                if (nudge1A != null) nudge1A.setMessage(Component.literal("-15"));
                if (nudge1B != null) nudge1B.setMessage(Component.literal("-5"));
                if (nudge1C != null) nudge1C.setMessage(Component.literal("+5"));
                if (nudge1D != null) nudge1D.setMessage(Component.literal("+15"));
                if (nudge2A != null) nudge2A.setMessage(Component.literal("-1"));
                if (nudge2B != null) nudge2B.setMessage(Component.literal("+1"));
                if (nudge2C != null) nudge2C.setMessage(Component.literal("+5"));
                if (lock1Btn != null) {
                    lock1Btn.setMessage(Component.literal(selP.edgeArc
                            ? (selP.lockBase ? "[Edge: LOCK]" : "Lock Edge")
                            : (selP.lockBase ? "[Base: LOCK]" : "Lock Base")));
                }
                if (lock2Btn != null) {
                    lock2Btn.setMessage(Component.literal(selP.edgeArc
                            ? (selP.lockRay ? "[End: LOCK]" : "Lock End")
                            : (selP.lockRay ? "[Ray: LOCK]" : "Lock Ray")));
                }
            }
            boolean guideChanged = (key != lastGuideKey);
            if (val1Input != null) {
                val1Input.visible = true;
                val1Input.active = true;
                val1Input.setEditable(true);
                if (!val1Input.isFocused() && (guideChanged || Double.isNaN(lastVal1) || Math.abs(v1 - lastVal1) > 0.05)) {
                    lastVal1 = v1;
                    val1Input.setValue(String.format("%.1f", v1));
                }
            }
            if (val2Input != null) {
                val2Input.visible = true;
                val2Input.active = true;
                val2Input.setEditable(true);
                if (!val2Input.isFocused() && (guideChanged || Double.isNaN(lastVal2) || Math.abs(v2 - lastVal2) > 0.05)) {
                    lastVal2 = v2;
                    val2Input.setValue(String.format("%.1f", v2));
                }
            }
            lastGuideKey = key;
        } else {
            lastGuideKey = 0;
            lastVal1 = Double.NaN;
            lastVal2 = Double.NaN;
            if (val1Input != null) {
                val1Input.visible = false;
                val1Input.active = false;
                val1Input.setEditable(false);
                val1Input.setFocused(false);
            }
            if (val2Input != null) {
                val2Input.visible = false;
                val2Input.active = false;
                val2Input.setEditable(false);
                val2Input.setFocused(false);
            }
        }
    }

    public void renderCard(GuiGraphics gg, Font font) {
        StudioGuiChrome.drawMcPanel(gg, x0, y0, w, h);
        MeasureGuideStore.MeasureRuler selR = MeasureGuideStore.get().getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = MeasureGuideStore.get().getSelectedProtractor();
        if (selR != null) {
            int locks = (selR.lockA ? 1 : 0) + (selR.lockB ? 1 : 0);
            String statusLbl = locks == 0 ? "Free" : (locks == 2 ? "2 Locked" : (selR.lockA ? "A Locked" : "B Locked"));
            int statusCol = locks > 0 ? 0xFFFF7777 : 0xFFAAAAAA;
            gg.drawString(font, "SCALE #" + selR.id, x0 + 8, y0 + 7, 0xFF55FFFF, false);
            gg.drawString(font, statusLbl, x0 + w - 8 - font.width(statusLbl), y0 + 7, statusCol, false);
            gg.drawString(font, String.format("A:%.0f,%.0f → B:%.0f,%.0f",
                    selR.a.x(), selR.a.z(), selR.b.x(), selR.b.z()),
                    x0 + 8, y0 + 18, 0xFFD0D8E0, false);

            StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div1Y, x0 + w - 8);
            gg.drawString(font, "MEASUREMENTS", x0 + 8, sec1Y, 0xFF55FFFF, false);
            String unitHint = "m / deg";
            gg.drawString(font, unitHint, x0 + w - 8 - font.width(unitHint), sec1Y, 0xFF888888, false);
            gg.drawString(font, "Len", x0 + 8, y0 + 51, 0xFFD0D8E0, false);
            gg.drawString(font, "Angle", x0 + 8, y0 + 70, 0xFFD0D8E0, false);
        } else if (selP != null) {
            int locks = (selP.lockBase ? 1 : 0) + (selP.lockRay ? 1 : 0);
            String statusLbl = selP.edgeArc
                    ? (locks == 0 ? "Free" : (locks == 2 ? "2 Locked" : (selP.lockBase ? "Edge Lock" : "End Lock")))
                    : (locks == 0 ? "Free" : (locks == 2 ? "2 Locked" : (selP.lockBase ? "Base Lock" : "Ray Lock")));
            int statusCol = locks > 0 ? 0xFFFF7777 : 0xFFAAAAAA;
            String titleLbl = (selP.edgeArc ? "ARC #" : "ANGLE #") + selP.id;
            String summaryLbl = selP.edgeArc
                    ? String.format("R:%.1fm · Δ%.1f° · L:%.1fm", selP.radius, selP.absSweepDeg(), selP.arcLength())
                    : String.format("C:%.0f,%.0f · Δ%.1f° · R:%.0fm",
                            selP.center.x(), selP.center.z(), selP.absSweepDeg(), selP.radius);
            gg.drawString(font, titleLbl, x0 + 8, y0 + 7, 0xFFFFCC55, false);
            gg.drawString(font, statusLbl, x0 + w - 8 - font.width(statusLbl), y0 + 7, statusCol, false);
            gg.drawString(font, summaryLbl, x0 + 8, y0 + 18, 0xFFD0D8E0, false);

            StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div1Y, x0 + w - 8);
            gg.drawString(font, "MEASUREMENTS", x0 + 8, sec1Y, 0xFF55FFFF, false);
            String unitHint = "deg / m";
            gg.drawString(font, unitHint, x0 + w - 8 - font.width(unitHint), sec1Y, 0xFF888888, false);
            gg.drawString(font, "Sweep", x0 + 8, y0 + 51, 0xFFD0D8E0, false);
            gg.drawString(font, selP.edgeArc ? "Rad" : "Arm R", x0 + 8, y0 + 70, 0xFFD0D8E0, false);
        }
        StudioGuiChrome.drawMcDividerH(gg, x0 + 8, div2Y, x0 + w - 8);
        gg.drawString(font, "LOCK & ACTIONS", x0 + 8, sec2Y, 0xFFFFCC55, false);
    }
}
