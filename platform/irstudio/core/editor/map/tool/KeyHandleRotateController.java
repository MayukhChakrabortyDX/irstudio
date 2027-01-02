package irstudio.core.editor.map.tool;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.render.MapDraw2D;
import irstudio.core.editor.map.TrackMapScreen;
import irstudio.core.editor.map.math.TrackSnapEngine;

import com.mojang.blaze3d.platform.Window;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.graph.GraphCompiler;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.Map;

public final class KeyHandleRotateController {
    private final TrackMapScreen screen;
    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapDraw2D draw2d;
    private final TrackSnapEngine trackSnap;

    private boolean active = false;
    private int nodeId = -1;
    private float origYaw = 0f;
    private boolean origManual = false;
    private Map<Integer, double[]> origHandles = null;
    private boolean flip180 = false;
    private boolean undoPushed = false;
    private double orbitPx = 48.0;
    private double virtDX = 48.0;
    private double virtDY = 0.0;
    private double lastMouseX = 0.0;
    private double lastMouseY = 0.0;
    private boolean cursorHidden = false;

    public KeyHandleRotateController(TrackMapScreen screen, IMathAdapter math, MapCamera camera, MapDraw2D draw2d, TrackSnapEngine trackSnap) {
        this.screen = screen;
        this.math = math;
        this.camera = camera;
        this.draw2d = draw2d;
        this.trackSnap = trackSnap;
    }

    public boolean isActive() {
        return active;
    }

    public int nodeId() {
        return nodeId;
    }

    public void resetCursorOnClose() {
        setCursorHidden(false);
    }

    public void syncLastMouse(double mx, double my) {
        this.lastMouseX = mx;
        this.lastMouseY = my;
    }

    private void warpCursorToGui(double guiX, double guiY, int screenWidth, int screenHeight, int topBarH, int bottomBarH) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isWindowActive()) {
            return;
        }
        Window win = mc.getWindow();
        double clampedX = Math.max(6.0, Math.min(screenWidth - 6.0, guiX));
        double clampedY = Math.max(topBarH + 6.0, Math.min(screenHeight - bottomBarH - 6.0, guiY));
        double winX = clampedX * ((double) win.getScreenWidth() / Math.max(1, win.getGuiScaledWidth()));
        double winY = clampedY * ((double) win.getScreenHeight() / Math.max(1, win.getGuiScaledHeight()));
        GLFW.glfwSetCursorPos(win.getWindow(), winX, winY);
        screen.setLastMousePos(clampedX, clampedY);
    }

    private void setCursorHidden(boolean hidden) {
        if (this.cursorHidden == hidden) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            GLFW.glfwSetInputMode(mc.getWindow().getWindow(), GLFW.GLFW_CURSOR,
                    hidden ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
        }
        this.cursorHidden = hidden;
    }

    public void start(TrackGraphSession session, int screenWidth, int screenHeight, int topBarH, int bottomBarH, double mouseX, double mouseY) {
        if (session.getSelectedCount() != 1) {
            screen.showToast("Select a single node to rotate its handle (E)");
            return;
        }
        TrackNode node = session.getNode(session.getSelectedNodeId());
        if (node == null) {
            screen.showToast("Select a single node to rotate its handle (E)");
            return;
        }
        screen.onKeyRotateStarted();
        this.active = true;
        this.nodeId = node.id;
        this.origYaw = node.yaw;
        this.origManual = node.yawManuallySet;
        this.origHandles = session.captureConnectedHandleLengths(node.id);
        this.undoPushed = false;
        this.flip180 = false;
        double hLen = session.getSelectedHandleLength();
        this.orbitPx = Double.isFinite(hLen) ? Math.max(36.0, Math.min(96.0, hLen * camera.pixelsPerBlock())) : 48.0;
        IVec3d fwd = math.fromYaw(1.0, node.yaw);
        double dsx = camera.dirToScreenX(fwd.x(), fwd.z());
        double dsy = camera.dirToScreenY(fwd.x(), fwd.z());
        double dn = Math.hypot(dsx, dsy);
        if (dn > 1e-4) {
            this.virtDX = (dsx / dn) * orbitPx;
            this.virtDY = (dsy / dn) * orbitPx;
        } else {
            this.virtDX = orbitPx;
            this.virtDY = 0.0;
        }
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        setCursorHidden(true);
        if (mouseX < 24.0 || mouseX > screenWidth - 24.0
                || mouseY < topBarH + 24.0 || mouseY > screenHeight - bottomBarH - 24.0) {
            double cx = screenWidth * 0.5;
            double cy = screenHeight * 0.5;
            warpCursorToGui(cx, cy, screenWidth, screenHeight, topBarH, bottomBarH);
            this.lastMouseX = cx;
            this.lastMouseY = cy;
        }
    }

    public void confirm(int screenWidth, int screenHeight, int topBarH, int bottomBarH) {
        if (this.cursorHidden) {
            TrackNode n = TrackGraphSession.get().getNode(this.nodeId);
            if (n != null) {
                double nsx = camera.worldToScreenX(n.pos.x(), n.pos.z());
                double nsy = camera.worldToScreenY(n.pos.x(), n.pos.z());
                if (nsx >= 0.0 && nsx <= screenWidth && nsy >= topBarH && nsy <= screenHeight - bottomBarH) {
                    IVec3d fwd = math.fromYaw(1.0, n.yaw);
                    double dsx = camera.dirToScreenX(fwd.x(), fwd.z());
                    double dsy = camera.dirToScreenY(fwd.x(), fwd.z());
                    double dn = Math.hypot(dsx, dsy);
                    if (dn > 1e-4) {
                        warpCursorToGui(nsx + (dsx / dn) * orbitPx, nsy + (dsy / dn) * orbitPx, screenWidth, screenHeight, topBarH, bottomBarH);
                    }
                }
            }
            setCursorHidden(false);
        }
        this.active = false;
        this.nodeId = -1;
        this.origHandles = null;
        this.undoPushed = false;
        screen.onKeyRotateEnded();
    }

    public void update(TrackGraphSession session, double mouseX, double mouseY, boolean isPanning,
                int screenWidth, int screenHeight, int topBarH, int bottomBarH) {
        if (!active) {
            return;
        }
        TrackNode rotNode = session.getNode(nodeId);
        if (rotNode == null || session.getSelectedCount() != 1 || !Minecraft.getInstance().isWindowActive()) {
            confirm(screenWidth, screenHeight, topBarH, bottomBarH);
            return;
        }
        double mdx = mouseX - lastMouseX;
        double mdy = mouseY - lastMouseY;
        lastMouseX = mouseX;
        lastMouseY = mouseY;

        if (!isPanning) {
            boolean freeForm = Screen.hasAltDown();
            virtDX += mdx;
            virtDY += mdy;
            double vdist = Math.hypot(virtDX, virtDY);
            if (!freeForm && vdist > 1e-3) {
                virtDX = (virtDX / vdist) * orbitPx;
                virtDY = (virtDY / vdist) * orbitPx;
            }

            double nsx = camera.worldToScreenX(rotNode.pos.x(), rotNode.pos.z());
            double nsy = camera.worldToScreenY(rotNode.pos.x(), rotNode.pos.z());
            double aimWX = camera.screenToWorldX(nsx + virtDX, nsy + virtDY);
            double aimWZ = camera.screenToWorldZ(nsx + virtDX, nsy + virtDY);
            double dist = Math.hypot(aimWX - rotNode.pos.x(), aimWZ - rotNode.pos.z());
            if (dist > 0.25) {
                TrackSnapEngine.HandleGuideSnap hSnap = freeForm ? null : trackSnap.snapHandleBearing(rotNode.pos.x(), rotNode.pos.z(), aimWX, aimWZ, false);
                float aimYaw = (hSnap != null)
                        ? hSnap.yaw()
                        : TrackNode.normalizeYaw(math.toYaw(math.vec3d(aimWX - rotNode.pos.x(), 0.0, aimWZ - rotNode.pos.z())));
                float targetNodeYaw = TrackNode.normalizeYaw(aimYaw + (flip180 ? 180f : 0f));
                if (!undoPushed && GraphCompiler.angleDelta(targetNodeYaw, origYaw) > 0.05f) {
                    session.pushUndoSnapshot();
                    undoPushed = true;
                }
                session.setNodeYawRaw(rotNode.id, targetNodeYaw, true);
                if (freeForm && dist >= 1.0) {
                    if (Double.isFinite(session.getSelectedHandleLength())) {
                        if (!undoPushed) {
                            session.pushUndoSnapshot();
                            undoPushed = true;
                        }
                        session.setNodeHandleLengthRaw(rotNode.id, dist);
                    }
                    orbitPx = Math.max(36.0, Math.min(96.0, Math.hypot(virtDX, virtDY)));
                }
                screen.setActiveHandleFeedback(hSnap, rotNode.pos, freeForm ? dist : (orbitPx / Math.max(0.1, camera.pixelsPerBlock())));
            } else {
                screen.setActiveHandleFeedback(null, rotNode.pos, 0.0);
            }

            // Re-center hidden OS cursor only near screen edges so user can spin endlessly without per-frame warping
            if (mouseX < 20.0 || mouseX > screenWidth - 20.0
                    || mouseY < topBarH + 20.0 || mouseY > screenHeight - bottomBarH - 20.0) {
                double cx = screenWidth * 0.5;
                double cy = screenHeight * 0.5;
                warpCursorToGui(cx, cy, screenWidth, screenHeight, topBarH, bottomBarH);
                lastMouseX = cx;
                lastMouseY = cy;
            }
        }
    }

    public void cancel(TrackGraphSession session, int screenWidth, int screenHeight, int topBarH, int bottomBarH) {
        if (nodeId >= 0) {
            session.setNodeYawRaw(nodeId, origYaw, origManual);
            session.restoreConnectedHandleLengths(origHandles);
        }
        confirm(screenWidth, screenHeight, topBarH, bottomBarH);
        screen.showToast("Handle rotation cancelled");
    }

    public boolean handleMouseClick(double mx, double my, int button, int screenWidth, int screenHeight, int topBarH, int bottomBarH) {
        if (!active) {
            return false;
        }
        if (button == 0) {
            TrackNode n = TrackGraphSession.get().getNode(nodeId);
            confirm(screenWidth, screenHeight, topBarH, bottomBarH);
            if (n != null) {
                screen.showToast(String.format("Handle yaw set to %.1f°", n.yaw));
            }
            return true;
        }
        if (button == 1 || button == 2) {
            screen.startPan(mx, my, button);
            return true;
        }
        return true;
    }

    public boolean handleScroll(double scrollY) {
        if (!active) {
            return false;
        }
        TrackGraphSession session = TrackGraphSession.get();
        double curLen = session.getSelectedHandleLength();
        if (Double.isFinite(curLen)) {
            if (!undoPushed) {
                session.pushUndoSnapshot();
                undoPushed = true;
            }
            double step = Screen.hasShiftDown() ? 5.0 : 1.0;
            double nextLen = Math.max(1.0, curLen + (scrollY > 0 ? step : -step));
            session.setNodeHandleLengthRaw(nodeId, nextLen);
            screen.showToast(String.format("Handle length → %.1fm", session.getSelectedHandleLength()));
        }
        return true;
    }

    public boolean handleKeyPressed(int keyCode, TrackGraphSession session, int screenWidth, int screenHeight, int topBarH, int bottomBarH) {
        if (!active) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_E || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            TrackNode n = session.getNode(nodeId);
            confirm(screenWidth, screenHeight, topBarH, bottomBarH);
            if (n != null) {
                screen.showToast(String.format("Handle yaw set to %.1f°", n.yaw));
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            cancel(session, screenWidth, screenHeight, topBarH, bottomBarH);
            return true;
        }
        return true;
    }

    public void renderDial(GuiGraphics gg, Font font, TrackGraphSession session, TrackSnapEngine.HandleGuideSnap activeHandleSnap) {
        if (!active) {
            return;
        }
        TrackNode rotNode = session.getNode(nodeId);
        if (rotNode == null) {
            return;
        }
        double nsx = camera.worldToScreenX(rotNode.pos.x(), rotNode.pos.z());
        double nsy = camera.worldToScreenY(rotNode.pos.x(), rotNode.pos.z());
        boolean freeForm = Screen.hasAltDown();

        int ringCol = freeForm ? 0x33FFDD66 : 0x66FFDD66;
        int ringSegs = 36;
        for (int i = 0; i < ringSegs; i++) {
            double a0 = (i * Math.PI * 2.0) / ringSegs;
            double a1 = ((i + 1) * Math.PI * 2.0) / ringSegs;
            draw2d.drawLine(gg,
                    nsx + Math.cos(a0) * orbitPx, nsy + Math.sin(a0) * orbitPx,
                    nsx + Math.cos(a1) * orbitPx, nsy + Math.sin(a1) * orbitPx,
                    ringCol, 1);
        }

        int inx = (int) Math.round(nsx);
        int iny = (int) Math.round(nsy);
        int rr = 8;
        gg.fill(inx - rr, iny - rr, inx + rr + 1, iny - rr + 1, 0xFFFFDD44);
        gg.fill(inx - rr, iny + rr, inx + rr + 1, iny + rr + 1, 0xFFFFDD44);
        gg.fill(inx - rr, iny - rr, inx - rr + 1, iny + rr + 1, 0xFFFFDD44);
        gg.fill(inx + rr, iny - rr, inx + rr + 1, iny + rr + 1, 0xFFFFDD44);

        double knobSX;
        double knobSY;
        int spokeCol;
        if (freeForm) {
            knobSX = nsx + virtDX;
            knobSY = nsy + virtDY;
            spokeCol = 0xFFFFDD66;
        } else {
            IVec3d knobDir = math.fromYaw(1.0, rotNode.yaw);
            double kdx = camera.dirToScreenX(knobDir.x(), knobDir.z());
            double kdy = camera.dirToScreenY(knobDir.x(), knobDir.z());
            double kn = Math.hypot(kdx, kdy);
            knobSX = kn > 1e-4 ? nsx + (kdx / kn) * orbitPx : (nsx + virtDX);
            knobSY = kn > 1e-4 ? nsy + (kdy / kn) * orbitPx : (nsy + virtDY);
            spokeCol = activeHandleSnap != null ? 0xFF55FFFF : 0xFFFFAA22;
        }
        draw2d.drawLine(gg, nsx, nsy, knobSX, knobSY, 0xCC000000, 4);
        draw2d.drawLine(gg, nsx, nsy, knobSX, knobSY, spokeCol, 2);

        int ikx = (int) Math.round(knobSX);
        int iky = (int) Math.round(knobSY);
        gg.fill(ikx - 5, iky - 5, ikx + 6, iky + 6, 0xFF000000);
        gg.fill(ikx - 4, iky - 4, ikx + 5, iky + 5, spokeCol);
        gg.fill(ikx - 1, iky - 1, ikx + 2, iky + 2, 0xFFFFFFFF);

        if (freeForm) {
            double hLen = session.getSelectedHandleLength();
            String yLbl = Double.isFinite(hLen)
                    ? String.format("∠ %.1f° · H:%.1fm [FREE]", rotNode.yaw, hLen)
                    : String.format("∠ %.1f° [FREE]", rotNode.yaw);
            int bw = font.width(yLbl);
            int lx = ikx + 10;
            int ly = iky - 10;
            gg.fill(lx - 2, ly - 1, lx + bw + 2, ly + 9, 0xDD10141A);
            gg.drawString(font, yLbl, lx, ly, 0xFFFFDD66, false);
        } else if (activeHandleSnap == null) {
            String yLbl = String.format("∠ %.1f°", rotNode.yaw);
            int bw = font.width(yLbl);
            int lx = ikx + 10;
            int ly = iky - 10;
            gg.fill(lx - 2, ly - 1, lx + bw + 2, ly + 9, 0xDD10141A);
            gg.drawString(font, yLbl, lx, ly, 0xFFFFDD66, false);
        }
    }
}
