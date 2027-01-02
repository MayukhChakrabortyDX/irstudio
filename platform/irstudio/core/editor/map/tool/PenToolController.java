package irstudio.core.editor.map.tool;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.math.TrackCurveMath;
import irstudio.core.editor.map.TrackMapScreen;
import irstudio.core.editor.map.math.TrackSnapEngine;

import irstudio.core.adapters.client.IClientAdapter;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Handles Pen-mode interactions: Line, Arc (tangent / 3-point), Curve (drag handle),
 * and S-Curve placement plus single-structure completion.
 */
public final class PenToolController {
    private final TrackMapScreen screen;
    private final IMathAdapter math;
    private final IClientAdapter client;
    private final MapCamera camera;
    private final MeasureGuideStore guides;
    private final TrackCurveMath curveMath;
    private final TrackSnapEngine trackSnap;

    public IVec3d penArcEndPos = null;
    public boolean penDraggingCurve = false;
    public boolean penDragIsNewStart = false;
    public IVec3d penCurveTargetPos = null;
    public float penCurveDragYaw = 0f;
    public double penCurveDragHandleLen = 0.0;
    public boolean penCurveDragged = false;
    public double penStartCustomHandleLen = 0.0;
    public boolean penSingleStructure = true;

    public PenToolController(
            TrackMapScreen screen,
            IMathAdapter math,
            IClientAdapter client,
            MapCamera camera,
            MeasureGuideStore guides,
            TrackCurveMath curveMath,
            TrackSnapEngine trackSnap
    ) {
        this.screen = screen;
        this.math = math;
        this.client = client;
        this.camera = camera;
        this.guides = guides;
        this.curveMath = curveMath;
        this.trackSnap = trackSnap;
    }

    public void resetDrawingState() {
        this.penArcEndPos = null;
        this.penDraggingCurve = false;
        this.penDragIsNewStart = false;
        this.penCurveTargetPos = null;
        this.penCurveDragHandleLen = 0.0;
        this.penCurveDragged = false;
    }

    public void clearStartCustomHandleLen() {
        this.penStartCustomHandleLen = 0.0;
    }

    public boolean handleEscape() {
        if (penArcEndPos != null || penDraggingCurve) {
            resetDrawingState();
            return true;
        }
        return false;
    }

    public void toggleSingleStructure() {
        penSingleStructure = !penSingleStructure;
        screen.syncPenModeWidgets();
        screen.showToast(penSingleStructure
                ? "Pen: Single Structure (selects structure in Select mode)"
                : "Pen: Continuous Chain");
    }

    public IVec3d computeStraightTarget(TrackNode sel, double rawWX, double rawWZ, double baseY, TrackGraphSession session) {
        boolean lockAxis = !screen.gui().hasAltDown()
                && (sel.kind == TrackNode.NodeKind.SWITCH_ROOT || sel.yawManuallySet || session.countEdgesForNode(sel.id) > 0);
        if (lockAxis) {
            IVec3d fwd = math.fromYaw(1.0, sel.yaw);
            double proj = (rawWX - sel.pos.x()) * fwd.x() + (rawWZ - sel.pos.z()) * fwd.z();
            double gridStep = screen.gridStep();
            double step = gridStep > 0.0 ? gridStep : 0.5;
            double snappedProj = Math.round(proj / step) * step;
            return math.vec3d(sel.pos.x() + fwd.x() * snappedProj, baseY, sel.pos.z() + fwd.z() * snappedProj);
        }
        return trackSnap.applySnaps(session, rawWX, rawWZ, baseY, sel.id, sel, screen.gridStep());
    }

    public boolean handleLeftClick(
            TrackGraphSession session,
            SelectToolController selectTool,
            double rawWX,
            double rawWZ,
            double y,
            IVec3d rawWorld,
            double pickRadius
    ) {
        double gridStep = screen.gridStep();
        TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
        if (nearHandle != null) {
            selectTool.startHandleDrag(session, nearHandle);
            return true;
        }
        if (screen.penMode == TrackMapScreen.PenMode.ARC && penArcEndPos != null) {
            TrackNode sel = session.getNode(session.getSelectedNodeId());
            boolean placed = false;
            List<Integer> placedIds = null;
            if (sel != null) {
                Set<Integer> beforeIds = captureNodeIds(session);
                IVec3d snappedBulge = trackSnap.applySnaps(session, rawWX, rawWZ, y, sel.id, null, gridStep);
                TrackGraphSession.ThreePointArcSolution sol = TrackGraphSession.solveThreePointArc(math, sel.pos, snappedBulge, penArcEndPos);
                if (sol != null) {
                    if (session.addThreePointArc(penArcEndPos, sol)) {
                        placed = true;
                        placedIds = collectCreatedStructureIds(session, sel.id, beforeIds);
                        screen.showToast(String.format("Placed arc R%.0fm (%.0f°)%s",
                                sol.radius(), sol.sweepDeg(), sol.needsSplit() ? " [2 segments]" : ""));
                    } else {
                        screen.showToast("Edge limit reached — could not place arc");
                    }
                } else {
                    int beforeE = session.getEdgeCount();
                    session.addStraightSegment(penArcEndPos, sel.yaw);
                    placed = (session.getEdgeCount() > beforeE);
                    if (placed) {
                        placedIds = collectCreatedStructureIds(session, sel.id, beforeIds);
                    }
                    screen.showToast("Collinear — placed straight segment");
                }
            }
            penArcEndPos = null;
            penStartCustomHandleLen = 0.0;
            if (placed && penSingleStructure) {
                finishSinglePenStructure(placedIds);
            }
            return true;
        }
        TrackNode near = session.findNearestNode(rawWorld, pickRadius);
        if (near != null) {
            penArcEndPos = null;
            penStartCustomHandleLen = 0.0;
            if (session.getSelectedNodeId() != null && session.getSelectedNodeId() == near.id) {
                session.startNewChain();
            } else if (session.getSelectedNodeId() != null) {
                int startId = session.getSelectedNodeId();
                int beforeE = session.getEdgeCount();
                session.connectNodes(startId, near.id);
                if (penSingleStructure && session.getEdgeCount() > beforeE) {
                    finishSinglePenStructure(Collections.unmodifiableList(Arrays.asList(startId, near.id)));
                }
            } else {
                session.setSelectedNodeId(near.id);
            }
            return true;
        }
        TrackNode penAnchor = session.getNode(session.getSelectedNodeId());
        IVec3d snappedPos = trackSnap.applySnaps(session, rawWX, rawWZ, y, penAnchor != null ? penAnchor.id : -1, penAnchor, gridStep);
        float defaultYaw = client.hasPlayer()
                ? TrackNode.normalizeYaw(-client.getPlayerYRot())
                : 0f;

        switch (screen.penMode) {
            case STRAIGHT: {
                int beforeE = session.getEdgeCount();
                Set<Integer> beforeIds = (penSingleStructure && penAnchor != null) ? captureNodeIds(session) : null;
                IVec3d target = (penAnchor != null)
                        ? computeStraightTarget(penAnchor, rawWX, rawWZ, y, session)
                        : snappedPos;
                session.addStraightSegment(target, defaultYaw);
                penStartCustomHandleLen = 0.0;
                if (penSingleStructure && penAnchor != null && session.getEdgeCount() > beforeE) {
                    finishSinglePenStructure(collectCreatedStructureIds(session, penAnchor.id, beforeIds));
                }
                break;
            }
            case ARC: {
                if (penAnchor == null) {
                    float startYaw = TrackCurveMath.inferGuideStartYaw(guides, snappedPos, defaultYaw);
                    session.addStartNode(snappedPos, startYaw, true);
                    penStartCustomHandleLen = 0.0;
                } else {
                    Set<Integer> beforeIds = penSingleStructure ? captureNodeIds(session) : null;
                    boolean ok = session.addTangentArcNode(snappedPos);
                    if (!ok) {
                        screen.showToast("Arc sweep too sharp — click closer or split into 2 arcs");
                    }
                    penStartCustomHandleLen = 0.0;
                    if (ok && penSingleStructure) {
                        finishSinglePenStructure(collectCreatedStructureIds(session, penAnchor.id, beforeIds));
                    }
                }
                break;
            }
            case CURVE: {
                penDraggingCurve = true;
                penDragIsNewStart = (penAnchor == null);
                penCurveTargetPos = snappedPos;
                penCurveDragged = false;
                penCurveDragHandleLen = 0.0;
                penCurveDragYaw = (penAnchor != null)
                        ? math.toYaw(snappedPos.subtract(penAnchor.pos))
                        : defaultYaw;
                break;
            }
            case S_CURVE: {
                int beforeE = session.getEdgeCount();
                Set<Integer> beforeIds = (penSingleStructure && penAnchor != null) ? captureNodeIds(session) : null;
                if (penAnchor == null) {
                    session.addStartNode(snappedPos, defaultYaw, false);
                } else if (penAnchor.pos.distanceTo(snappedPos) >= 1.5) {
                    TrackCurveMath.SCurveParams sp = curveMath.computeSCurveParams(penAnchor, snappedPos, session);
                    if (penAnchor.kind != TrackNode.NodeKind.SWITCH_ROOT
                            && !penAnchor.yawManuallySet
                            && session.countEdgesForNode(penAnchor.id) == 0) {
                        penAnchor.yaw = sp.depYaw();
                        penAnchor.yawManuallySet = true;
                    }
                    session.addCustomCurveNode(snappedPos, sp.depYaw(), sp.handleLen(), sp.handleLen(), true);
                }
                penStartCustomHandleLen = 0.0;
                if (penSingleStructure && penAnchor != null && session.getEdgeCount() > beforeE) {
                    finishSinglePenStructure(collectCreatedStructureIds(session, penAnchor.id, beforeIds));
                }
                break;
            }
        }
        return true;
    }

    public boolean handleLeftDrag(double mx, double my) {
        if (!penDraggingCurve || penCurveTargetPos == null) {
            return false;
        }
        double rawWX = camera.screenToWorldX(mx, my);
        double rawWZ = camera.screenToWorldZ(mx, my);
        double ddx = rawWX - penCurveTargetPos.x();
        double ddz = rawWZ - penCurveTargetPos.z();
        double dist = Math.hypot(ddx, ddz);
        if (dist >= Math.max(0.8, 6.0 / camera.pixelsPerBlock())) {
            penCurveDragged = true;
            TrackSnapEngine.HandleGuideSnap hSnap = trackSnap.snapHandleBearing(penCurveTargetPos.x(), penCurveTargetPos.z(), rawWX, rawWZ);
            float yaw = hSnap != null ? hSnap.yaw() : TrackNode.normalizeYaw(math.toYaw(math.vec3d(ddx, 0.0, ddz)));
            penCurveDragYaw = TrackNode.normalizeYaw(yaw);
            penCurveDragHandleLen = Math.max(1.5, Math.min(200.0, dist));
            screen.setActiveHandleFeedback(hSnap, penCurveTargetPos, penCurveDragHandleLen);
        }
        return true;
    }

    public boolean handleLeftRelease(TrackGraphSession session) {
        if (!penDraggingCurve) {
            return false;
        }
        boolean edgeAdded = false;
        List<Integer> placedIds = null;
        if (penCurveTargetPos != null) {
            if (penDragIsNewStart) {
                session.addStartNode(penCurveTargetPos, penCurveDragYaw, penCurveDragged);
                penStartCustomHandleLen = penCurveDragged ? penCurveDragHandleLen : 0.0;
            } else {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                if (sel != null) {
                    int beforeE = session.getEdgeCount();
                    Set<Integer> beforeIds = penSingleStructure ? captureNodeIds(session) : null;
                    float finalEndYaw = penCurveDragged ? penCurveDragYaw : math.toYaw(penCurveTargetPos.subtract(sel.pos));
                    double hA = penStartCustomHandleLen;
                    double hB = penCurveDragged ? penCurveDragHandleLen : 0.0;
                    session.addCustomCurveNode(penCurveTargetPos, finalEndYaw, hA, hB, penCurveDragged);
                    edgeAdded = (session.getEdgeCount() > beforeE);
                    if (edgeAdded && penSingleStructure) {
                        placedIds = collectCreatedStructureIds(session, sel.id, beforeIds);
                    }
                    penStartCustomHandleLen = penCurveDragged ? penCurveDragHandleLen : 0.0;
                }
            }
        }
        if (edgeAdded && penSingleStructure) {
            finishSinglePenStructure(placedIds);
        } else {
            resetDrawingState();
        }
        screen.setActiveHandleFeedback(null, null, 0.0);
        return true;
    }

    public void handleRightClick(TrackGraphSession session) {
        if (penArcEndPos != null || penDraggingCurve) {
            resetDrawingState();
        } else {
            penStartCustomHandleLen = 0.0;
            session.startNewChain();
        }
    }

    private static Set<Integer> captureNodeIds(TrackGraphSession session) {
        Set<Integer> ids = new HashSet<>();
        for (TrackNode n : session.getNodes()) {
            ids.add(n.id);
        }
        return ids;
    }

    private static List<Integer> collectCreatedStructureIds(TrackGraphSession session, int anchorId, Set<Integer> beforeIds) {
        List<Integer> ids = new ArrayList<>();
        if (session.getNode(anchorId) != null) {
            ids.add(anchorId);
        }
        for (TrackNode n : session.getNodes()) {
            if (!beforeIds.contains(n.id) && n.id != anchorId) {
                ids.add(n.id);
            }
        }
        return ids;
    }

    private void finishSinglePenStructure(List<Integer> structureNodeIds) {
        this.penStartCustomHandleLen = 0.0;
        resetDrawingState();
        TrackGraphSession session = TrackGraphSession.get();
        if (structureNodeIds != null && !structureNodeIds.isEmpty()) {
            session.setSelectedNodeIds(structureNodeIds);
        } else {
            session.startNewChain();
        }
        screen.setToolMode(TrackMapScreen.ToolMode.SELECT);
        screen.showToast("Structure selected — Select mode");
    }
}
