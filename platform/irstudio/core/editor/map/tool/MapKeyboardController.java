package irstudio.core.editor.map.tool;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.adapters.gui.GuiKey;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.TrackSettingsScreen;
import irstudio.core.graph.TrackGraphSession;

public final class MapKeyboardController {
    private final TrackMapScreen screen;

    public MapKeyboardController(TrackMapScreen screen) {
        this.screen = screen;
    }

    public boolean keyReleased(int keyCode) {
        if (keyCode == GuiKey.KEY_SPACE) {
            screen.setSpaceHeld(false);
            return true;
        }
        return false;
    }

    public boolean keyPressed(int keyCode, TrackGraphSession session) {
        if (screen.gui().hasControlDown()) {
            if (keyCode == GuiKey.KEY_Z) {
                if (screen.gui().hasShiftDown()) {
                    session.redo();
                } else {
                    session.undo();
                }
                return true;
            }
            if (keyCode == GuiKey.KEY_Y) {
                session.redo();
                return true;
            }
            if (keyCode == GuiKey.KEY_A) {
                session.selectAll();
                screen.setSelectTool();
                screen.showToast("Selected all " + session.getSelectedCount() + " node(s)");
                return true;
            }
            if (keyCode == GuiKey.KEY_C) {
                screen.copySelectionWithToast();
                return true;
            }
            if (keyCode == GuiKey.KEY_X) {
                if (session.copySelected() > 0) {
                    int n = session.getSelectedCount();
                    session.deleteSelectedNode();
                    screen.showToast("Cut " + n + " node(s)");
                }
                return true;
            }
            if (keyCode == GuiKey.KEY_V) {
                screen.pasteClipboardAt(true);
                return true;
            }
            if (keyCode == GuiKey.KEY_D) {
                screen.duplicateSelectionWithToast();
                return true;
            }
        }
        switch (keyCode) {
            case GuiKey.KEY_1:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.STRAIGHT);
                    return true;
                }
                if (screen.isProtractorTool()) {
                    screen.setAngleMode(TrackMapScreen.AngleMode.CENTER);
                    return true;
                }
                break;
            case GuiKey.KEY_2:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.ARC);
                    return true;
                }
                if (screen.isProtractorTool()) {
                    screen.setAngleMode(TrackMapScreen.AngleMode.EDGE_ARC);
                    return true;
                }
                break;
            case GuiKey.KEY_3:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.CURVE);
                    return true;
                }
                break;
            case GuiKey.KEY_4:
                if (screen.isPenTool()) {
                    screen.setPenMode(TrackMapScreen.PenMode.S_CURVE);
                    return true;
                }
                break;
            case GuiKey.KEY_5:
                if (screen.isPenTool()) {
                    screen.togglePenSingleStructure();
                    return true;
                }
                break;
            case GuiKey.KEY_X:
                if (screen.isPenTool()) {
                    screen.cyclePenMode();
                    return true;
                }
                break;
            case GuiKey.KEY_V:
                screen.setToolMode(TrackMapScreen.ToolMode.SELECT);
                return true;
            case GuiKey.KEY_P:
                screen.setToolMode(TrackMapScreen.ToolMode.PEN);
                return true;
            case GuiKey.KEY_S:
                screen.setToolMode(TrackMapScreen.ToolMode.SWITCH);
                return true;
            case GuiKey.KEY_T:
                screen.setToolMode(TrackMapScreen.ToolMode.RULER);
                return true;
            case GuiKey.KEY_O:
                screen.setToolMode(TrackMapScreen.ToolMode.PROTRACTOR);
                return true;
            case GuiKey.KEY_B:
                screen.gui().setScreen(new TrackSettingsScreen(screen, screen.gui(), screen.rail()));
                return true;
            case GuiKey.KEY_H:
                screen.cycleMapViewMode();
                return true;
            case GuiKey.KEY_N:
                session.startNewChain();
                screen.setToolMode(TrackMapScreen.ToolMode.PEN);
                return true;
            case GuiKey.KEY_R: {
                float rStep = screen.gui().hasAltDown() ? 1f : 15f;
                session.rotateSelectedNode(screen.gui().hasShiftDown() ? -rStep : rStep);
                return true;
            }
            case GuiKey.KEY_E:
                screen.startKeyRotate(session);
                return true;
            case GuiKey.KEY_Y:
                screen.cycleElevationMode();
                return true;
            case GuiKey.KEY_G:
                screen.cycleGridStep();
                return true;
            case GuiKey.KEY_F:
                session.flipSelectedSwitch();
                return true;
            case GuiKey.KEY_L:
                if (session.getSelectedCount() >= 2) {
                    screen.straightenSelectedWithToast();
                    return true;
                }
                break;
            case GuiKey.KEY_DELETE:
            case GuiKey.KEY_BACKSPACE:
                if (MeasureGuideStore.get().hasSelection()) {
                    MeasureGuideStore.get().deleteSelected();
                    screen.showToast("Removed guide");
                } else {
                    session.deleteSelectedNode();
                }
                return true;
            case GuiKey.KEY_ENTER:
            case GuiKey.KEY_KP_ENTER:
                screen.commitAndClose();
                return true;
            case GuiKey.KEY_SPACE:
                screen.setSpaceHeld(true);
                return true;
            case GuiKey.KEY_UP:
            case GuiKey.KEY_DOWN:
            case GuiKey.KEY_LEFT:
            case GuiKey.KEY_RIGHT: {
                double sx = (keyCode == GuiKey.KEY_LEFT) ? -1.0 : (keyCode == GuiKey.KEY_RIGHT ? 1.0 : 0.0);
                double sy = (keyCode == GuiKey.KEY_UP) ? -1.0 : (keyCode == GuiKey.KEY_DOWN ? 1.0 : 0.0);
                if (session.getSelectedCount() > 0) {
                    double step = screen.gui().hasShiftDown() ? 10.0 : (screen.gui().hasAltDown() ? 0.5 : 1.0);
                    IVec3d wDelta = screen.screenDeltaToWorld(sx * step, sy * step);
                    session.nudgeSelectedXZ(wDelta.x(), wDelta.z());
                    screen.showToast(String.format("Nudged %d node(s) by %.1fm", session.getSelectedCount(), step));
                } else {
                    double panStep = Math.max(12.0, (screen.gui().hasShiftDown() ? 320.0 : 120.0) / screen.camera().pixelsPerBlock());
                    IVec3d wDelta = screen.screenDeltaToWorld(sx * panStep, sy * panStep);
                    screen.camera().setCenter(screen.camera().centerX() + wDelta.x(), screen.camera().centerZ() + wDelta.z());
                }
                return true;
            }
            case GuiKey.KEY_HOME:
            case GuiKey.KEY_0:
            case GuiKey.KEY_KP_0:
                screen.fitViewToGraph();
                return true;
            case GuiKey.KEY_ESCAPE:
                screen.handleEscape(session);
                return true;
            case GuiKey.KEY_M:
                screen.onClose();
                return true;
            default:
                return false;
        }
        return false;
    }
}
