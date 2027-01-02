package irstudio.core.editor.map.tool;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.TrackSettingsScreen;
import irstudio.core.graph.TrackGraphSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

public final class MapKeyboardController {
    private final TrackMapScreen screen;

    public MapKeyboardController(TrackMapScreen screen) {
        this.screen = screen;
    }

    public boolean keyReleased(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_SPACE) {
            screen.setSpaceHeld(false);
            return true;
        }
        return false;
    }

    public boolean keyPressed(int keyCode, TrackGraphSession session) {
        if (Screen.hasControlDown()) {
            if (keyCode == GLFW.GLFW_KEY_Z) {
                if (Screen.hasShiftDown()) {
                    session.redo();
                } else {
                    session.undo();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_Y) {
                session.redo();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_A) {
                session.selectAll();
                screen.setSelectTool();
                screen.showToast("Selected all " + session.getSelectedCount() + " node(s)");
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_C) {
                screen.copySelectionWithToast();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_X) {
                if (session.copySelected() > 0) {
                    int n = session.getSelectedCount();
                    session.deleteSelectedNode();
                    screen.showToast("Cut " + n + " node(s)");
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_V) {
                screen.pasteClipboardAt(true);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_D) {
                screen.duplicateSelectionWithToast();
                return true;
            }
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_1:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.STRAIGHT);
                    return true;
                }
                if (screen.isProtractorTool()) {
                    screen.setAngleMode(TrackMapScreen.AngleMode.CENTER);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_2:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.ARC);
                    return true;
                }
                if (screen.isProtractorTool()) {
                    screen.setAngleMode(TrackMapScreen.AngleMode.EDGE_ARC);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_3:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.CURVE);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_4:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.S_CURVE);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_5:
                if (screen.isPenTool()) {
                    screen.togglePenSingleStructure();
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_X:
                if (screen.isPenTool()) {
                    screen.cyclePenMode();
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_V:
                screen.setToolMode(TrackMapScreen.ToolMode.SELECT);
                return true;
            case GLFW.GLFW_KEY_P:
                screen.setToolMode(TrackMapScreen.ToolMode.PEN);
                return true;
            case GLFW.GLFW_KEY_S:
                screen.setToolMode(TrackMapScreen.ToolMode.SWITCH);
                return true;
            case GLFW.GLFW_KEY_T:
                screen.setToolMode(TrackMapScreen.ToolMode.RULER);
                return true;
            case GLFW.GLFW_KEY_O:
                screen.setToolMode(TrackMapScreen.ToolMode.PROTRACTOR);
                return true;
            case GLFW.GLFW_KEY_B:
                Minecraft.getInstance().setScreen(new TrackSettingsScreen(screen));
                return true;
            case GLFW.GLFW_KEY_H:
                screen.cycleMapViewMode();
                return true;
            case GLFW.GLFW_KEY_N:
                session.startNewChain();
                screen.setToolMode(TrackMapScreen.ToolMode.PEN);
                return true;
            case GLFW.GLFW_KEY_R: {
                float rStep = Screen.hasAltDown() ? 1f : 15f;
                session.rotateSelectedNode(Screen.hasShiftDown() ? -rStep : rStep);
                return true;
            }
            case GLFW.GLFW_KEY_E:
                screen.startKeyRotate(session);
                return true;
            case GLFW.GLFW_KEY_Y:
                screen.cycleElevationMode();
                return true;
            case GLFW.GLFW_KEY_G:
                screen.cycleGridStep();
                return true;
            case GLFW.GLFW_KEY_F:
                session.flipSelectedSwitch();
                return true;
            case GLFW.GLFW_KEY_L:
                if (session.getSelectedCount() >= 2) {
                    screen.straightenSelectedWithToast();
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_DELETE:
            case GLFW.GLFW_KEY_BACKSPACE:
                if (MeasureGuideStore.get().hasSelection()) {
                    MeasureGuideStore.get().deleteSelected();
                    screen.showToast("Removed guide");
                } else {
                    session.deleteSelectedNode();
                }
                return true;
            case GLFW.GLFW_KEY_ENTER:
            case GLFW.GLFW_KEY_KP_ENTER:
                screen.commitAndClose();
                return true;
            case GLFW.GLFW_KEY_SPACE:
                screen.setSpaceHeld(true);
                return true;
            case GLFW.GLFW_KEY_UP:
            case GLFW.GLFW_KEY_DOWN:
            case GLFW.GLFW_KEY_LEFT:
            case GLFW.GLFW_KEY_RIGHT: {
                double sx = (keyCode == GLFW.GLFW_KEY_LEFT) ? -1.0 : (keyCode == GLFW.GLFW_KEY_RIGHT ? 1.0 : 0.0);
                double sy = (keyCode == GLFW.GLFW_KEY_UP) ? -1.0 : (keyCode == GLFW.GLFW_KEY_DOWN ? 1.0 : 0.0);
                if (session.getSelectedCount() > 0) {
                    double step = Screen.hasShiftDown() ? 10.0 : (Screen.hasAltDown() ? 0.5 : 1.0);
                    IVec3d wDelta = screen.screenDeltaToWorld(sx * step, sy * step);
                    session.nudgeSelectedXZ(wDelta.x(), wDelta.z());
                    screen.showToast(String.format("Nudged %d node(s) by %.1fm", session.getSelectedCount(), step));
                } else {
                    double panStep = Math.max(12.0, (Screen.hasShiftDown() ? 320.0 : 120.0) / screen.camera().pixelsPerBlock());
                    IVec3d wDelta = screen.screenDeltaToWorld(sx * panStep, sy * panStep);
                    screen.camera().setCenter(screen.camera().centerX() + wDelta.x(), screen.camera().centerZ() + wDelta.z());
                }
                return true;
            }
            case GLFW.GLFW_KEY_HOME:
            case GLFW.GLFW_KEY_0:
            case GLFW.GLFW_KEY_KP_0:
                screen.fitViewToGraph();
                return true;
            case GLFW.GLFW_KEY_ESCAPE:
                screen.handleEscape(session);
                return true;
            case GLFW.GLFW_KEY_M:
                screen.onClose();
                return true;
            default:
                return false;
        }
        return false;
    }
}
