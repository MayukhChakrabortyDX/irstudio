package irstudio.core.editor.map.tool;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.render.NodeSelectionRenderer;
import irstudio.core.editor.map.TrackMapScreen;
import irstudio.core.editor.map.math.TrackSnapEngine;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Handles Select-mode interactions: node drag & weld, Bézier handle drag,
 * box selection, group drag, corner scale drag, and right-click map actions.
 */
public final class SelectToolController {
    private final TrackMapScreen screen;
    private final IMathAdapter math;
    private final MapCamera camera;
    private final TrackSnapEngine trackSnap;
    private final NodeSelectionRenderer nodeSelectionRenderer;

    public Integer draggingNodeId = null;
    private boolean draggingNodeWasSelected = false;
    private boolean draggingNodeMoved = false;
    private boolean draggingNodeUndoPushed = false;
    private double nodeDragStartMouseX = 0.0;
    private double nodeDragStartMouseY = 0.0;
    public TrackNode weldTarget = null;

    public TrackGraphSession.HandleHit draggingHandle = null;

    public boolean isBoxSelecting = false;
    public double boxStartX;
    public double boxStartY;
    public double boxCurrX;
    public double boxCurrY;
    private boolean boxAdditive = false;

    public boolean isGroupDragging = false;
    private IVec3d groupDragOriginWorld = null;
    public IVec3d groupDragLastDelta;
    private int groupDragClickedNodeId = -1;
    private TrackEdge groupDragClickedEdge = null;
    private boolean groupDragFromEmptyBox = false;
    private Map<Integer, IVec3d> groupDragOrigPositions = null;
    private boolean groupDragMoved = false;
    private boolean groupDragUndoPushed = false;
    private boolean groupDragHadMulti = false;
    private double groupDragStartMouseX = 0.0;
    private double groupDragStartMouseY = 0.0;

    private int lastClickedNodeId = -1;
    private long lastClickTimeMs = 0L;
    private int lastClickedEdgeId = -1;
    private long lastEdgeClickTimeMs = 0L;

    public int draggingScaleCorner = -1;
    private Map<Integer, IVec3d> scaleOrigPositions = null;
    private Map<Integer, double[]> scaleOrigHandles = null;
    public IVec3d scaleCornerAnchorWorld = null;
    public IVec3d scaleCenterWorld = null;
    private IVec3d scaleStartMouseWorld = null;
    public double scaleLastFactor = 1.0;
    private boolean scaleUndoPushed = false;

    public SelectToolController(
            TrackMapScreen screen,
            IMathAdapter math,
            MapCamera camera,
            TrackSnapEngine trackSnap,
            NodeSelectionRenderer nodeSelectionRenderer
    ) {
        this.screen = screen;
        this.math = math;
        this.camera = camera;
        this.trackSnap = trackSnap;
        this.nodeSelectionRenderer = nodeSelectionRenderer;
        this.groupDragLastDelta = math.vec3dZero();
    }

    public void startHandleDrag(TrackGraphSession session, TrackGraphSession.HandleHit hit) {
        session.pushUndoSnapshot();
        this.draggingHandle = hit;
    }

    public void clearHandleDrag() {
        this.draggingHandle = null;
    }

    public boolean isInteracting() {
        return isBoxSelecting || isGroupDragging || draggingNodeId != null || draggingHandle != null;
    }

    public void resetGroupDragState() {
        this.isGroupDragging = false;
        this.groupDragOrigPositions = null;
        this.groupDragOriginWorld = null;
        this.groupDragLastDelta = math.vec3dZero();
        this.groupDragClickedNodeId = -1;
        this.groupDragClickedEdge = null;
        this.groupDragFromEmptyBox = false;
        this.groupDragMoved = false;
        this.groupDragUndoPushed = false;
        this.groupDragHadMulti = false;
    }

    public void resetScaleDragState() {
        this.draggingScaleCorner = -1;
        this.scaleOrigPositions = null;
        this.scaleOrigHandles = null;
        this.scaleCornerAnchorWorld = null;
        this.scaleCenterWorld = null;
        this.scaleStartMouseWorld = null;
        this.scaleLastFactor = 1.0;
        this.scaleUndoPushed = false;
    }

    public void resetAll() {
        this.draggingHandle = null;
        this.draggingNodeId = null;
        this.weldTarget = null;
        this.isBoxSelecting = false;
        resetGroupDragState();
        resetScaleDragState();
    }

    public boolean cancelScaleDragIfActive(TrackGraphSession session) {
        if (draggingScaleCorner == -1) {
            return false;
        }
        if (scaleOrigPositions != null && scaleCenterWorld != null) {
            session.scaleNodesFromSnapshot(scaleOrigPositions, scaleOrigHandles, scaleCenterWorld, 1.0);
        }
        resetScaleDragState();
        return true;
    }

    public boolean cancelBoxOrGroupDragIfActive(TrackGraphSession session) {
        if (isBoxSelecting) {
            isBoxSelecting = false;
            return true;
        }
        if (isGroupDragging) {
            if (groupDragOrigPositions != null) {
                session.moveNodesFromSnapshot(groupDragOrigPositions, math.vec3dZero());
            }
            resetGroupDragState();
            return true;
        }
        return false;
    }

    public boolean handleLeftClick(
            TrackGraphSession session,
            SwitchAndGuideToolController guideTool,
            double mx,
            double my,
            double rawWX,
            double rawWZ,
            double y,
            IVec3d rawWorld,
            double pickRadius
    ) {
        if (session.hasMultiSelection() && nodeSelectionRenderer.hasSelBoxBounds) {
            int corner = nodeSelectionRenderer.hitTestScaleCorner(mx, my, screen.toolMode == TrackMapScreen.ToolMode.SELECT);
            if (corner >= 0) {
                draggingScaleCorner = corner;
                scaleOrigPositions = session.captureSelectedPositions();
                scaleOrigHandles = session.captureSelectedInternalHandles();
                double sxSum = 0.0, szSum = 0.0;
                int scnt = 0;
                for (IVec3d p : scaleOrigPositions.values()) {
                    sxSum += p.x();
                    szSum += p.z();
                    scnt++;
                }
                scaleCenterWorld = scnt > 0 ? math.vec3d(sxSum / scnt, y, szSum / scnt) : rawWorld;
                double oppSX = (corner == 0 || corner == 2) ? nodeSelectionRenderer.selRawMaxSX : nodeSelectionRenderer.selRawMinSX;
                double oppSY = (corner == 0 || corner == 1) ? nodeSelectionRenderer.selRawMaxSY : nodeSelectionRenderer.selRawMinSY;
                scaleCornerAnchorWorld = math.vec3d(camera.screenToWorldX(oppSX, oppSY), y, camera.screenToWorldZ(oppSX, oppSY));
                scaleStartMouseWorld = rawWorld;
                scaleLastFactor = 1.0;
                scaleUndoPushed = false;
                return true;
            }
        }
        TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
        if (nearHandle != null) {
            MeasureGuideStore.get().clearSelection();
            startHandleDrag(session, nearHandle);
            return true;
        }
        TrackNode near = session.findNearestNode(rawWorld, pickRadius);
        if (near != null) {
            MeasureGuideStore.get().clearSelection();
            if (screen.gui().hasShiftDown()) {
                session.toggleNodeSelection(near.id);
                return true;
            }
            long now = System.currentTimeMillis();
            if (near.id == lastClickedNodeId && now - lastClickTimeMs < 350L) {
                int cnt = session.selectConnectedComponent(near.id);
                screen.showToast("Selected connected block (" + cnt + " nodes)");
                lastClickedNodeId = -1;
                return true;
            }
            lastClickedNodeId = near.id;
            lastClickTimeMs = now;
            if (session.isNodeSelected(near.id) && session.hasMultiSelection()) {
                isGroupDragging = true;
                groupDragOriginWorld = math.vec3d(rawWX, 0.0, rawWZ);
                groupDragStartMouseX = mx;
                groupDragStartMouseY = my;
                groupDragLastDelta = math.vec3dZero();
                groupDragOrigPositions = session.captureSelectedPositions();
                groupDragMoved = false;
                groupDragUndoPushed = false;
                groupDragHadMulti = true;
                groupDragClickedNodeId = near.id;
                groupDragClickedEdge = null;
                groupDragFromEmptyBox = false;
                return true;
            }
            draggingNodeWasSelected = (session.getSelectedNodeId() != null && session.getSelectedNodeId() == near.id);
            draggingNodeMoved = false;
            draggingNodeUndoPushed = false;
            nodeDragStartMouseX = mx;
            nodeDragStartMouseY = my;
            session.grabNode(near.id);
            draggingNodeId = near.id;
            weldTarget = null;
            return true;
        }
        TrackEdge nearEdge = session.findNearestEdge(rawWorld, pickRadius);
        if (nearEdge != null) {
            MeasureGuideStore.get().clearSelection();
            if (screen.gui().hasShiftDown()) {
                if (session.isNodeSelected(nearEdge.nodeAId) && session.isNodeSelected(nearEdge.nodeBId)) {
                    session.toggleNodeSelection(nearEdge.nodeAId);
                    session.toggleNodeSelection(nearEdge.nodeBId);
                } else {
                    session.addSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(nearEdge.nodeAId, nearEdge.nodeBId)));
                }
                return true;
            }
            long now = System.currentTimeMillis();
            if (nearEdge.id == lastClickedEdgeId && now - lastEdgeClickTimeMs < 350L) {
                int cnt = session.selectConnectedComponent(nearEdge.nodeAId);
                screen.showToast("Selected connected block (" + cnt + " nodes)");
                lastClickedEdgeId = -1;
                return true;
            }
            lastClickedEdgeId = nearEdge.id;
            lastEdgeClickTimeMs = now;
            boolean alreadyInMulti = session.hasMultiSelection()
                    && session.isNodeSelected(nearEdge.nodeAId)
                    && session.isNodeSelected(nearEdge.nodeBId);
            if (!alreadyInMulti) {
                session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(nearEdge.nodeAId, nearEdge.nodeBId)));
            }
            isGroupDragging = true;
            groupDragOriginWorld = math.vec3d(rawWX, 0.0, rawWZ);
            groupDragStartMouseX = mx;
            groupDragStartMouseY = my;
            groupDragLastDelta = math.vec3dZero();
            groupDragOrigPositions = session.captureSelectedPositions();
            groupDragMoved = false;
            groupDragUndoPushed = false;
            groupDragHadMulti = alreadyInMulti;
            groupDragClickedNodeId = -1;
            groupDragClickedEdge = nearEdge;
            groupDragFromEmptyBox = false;
            return true;
        }
        if (session.hasMultiSelection() && nodeSelectionRenderer.hasSelBoxBounds && !screen.gui().hasShiftDown()
                && mx >= nodeSelectionRenderer.selBoxX0 && mx <= nodeSelectionRenderer.selBoxX1
                && my >= nodeSelectionRenderer.selBoxY0 && my <= nodeSelectionRenderer.selBoxY1) {
            isGroupDragging = true;
            groupDragOriginWorld = math.vec3d(rawWX, 0.0, rawWZ);
            groupDragStartMouseX = mx;
            groupDragStartMouseY = my;
            groupDragLastDelta = math.vec3dZero();
            groupDragOrigPositions = session.captureSelectedPositions();
            groupDragMoved = false;
            groupDragUndoPushed = false;
            groupDragHadMulti = true;
            groupDragClickedNodeId = -1;
            groupDragClickedEdge = null;
            groupDragFromEmptyBox = true;
            return true;
        }
        MeasureGuideStore.HandleHit guideHit = MeasureGuideStore.get().findHandleHit(rawWorld, pickRadius);
        if (guideHit != null) {
            session.startNewChain();
            if (guideHit.kind() == MeasureGuideStore.HandleKind.RULER_A
                    || guideHit.kind() == MeasureGuideStore.HandleKind.RULER_B
                    || guideHit.kind() == MeasureGuideStore.HandleKind.RULER_BODY) {
                MeasureGuideStore.get().selectRuler(guideHit.id());
            } else {
                MeasureGuideStore.get().selectProtractor(guideHit.id());
            }
            guideTool.startGuideDrag(guideHit, rawWorld);
            return true;
        }
        MeasureGuideStore.get().clearSelection();
        isBoxSelecting = true;
        boxStartX = mx;
        boxStartY = my;
        boxCurrX = mx;
        boxCurrY = my;
        boxAdditive = screen.gui().hasShiftDown();
        return true;
    }

    public boolean handleLeftDrag(TrackGraphSession session, double mx, double my) {
        if (draggingScaleCorner != -1) {
            IVec3d currWorld = math.vec3d(camera.screenToWorldX(mx, my), scaleCenterWorld.y(), camera.screenToWorldZ(mx, my));
            IVec3d anchor = screen.gui().hasAltDown() ? scaleCenterWorld : scaleCornerAnchorWorld;
            double ox = scaleStartMouseWorld.x() - anchor.x();
            double oz = scaleStartMouseWorld.z() - anchor.z();
            double origDist = Math.hypot(ox, oz);
            if (origDist < 0.25) {
                anchor = scaleCenterWorld;
                ox = scaleStartMouseWorld.x() - anchor.x();
                oz = scaleStartMouseWorld.z() - anchor.z();
                origDist = Math.max(0.5, Math.hypot(ox, oz));
            }
            double cx = currWorld.x() - anchor.x();
            double cz = currWorld.z() - anchor.z();
            double currDist = Math.hypot(cx, cz);
            double dot = ox * cx + oz * cz;
            double factor = (dot <= 0.0) ? 0.2 : (currDist / origDist);
            if (screen.gui().hasShiftDown()) {
                factor = Math.round(factor * 10.0) / 10.0;
            }
            if (!scaleUndoPushed) {
                session.pushUndoSnapshot();
                scaleUndoPushed = true;
            }
            scaleLastFactor = session.scaleNodesFromSnapshot(scaleOrigPositions, scaleOrigHandles, anchor, factor);
            return true;
        }
        if (isBoxSelecting) {
            boxCurrX = mx;
            boxCurrY = my;
            return true;
        }
        if (isGroupDragging) {
            if (!groupDragMoved) {
                if (Math.hypot(mx - groupDragStartMouseX, my - groupDragStartMouseY) < 3.5) {
                    return true;
                }
                groupDragMoved = true;
                if (!groupDragUndoPushed) {
                    session.pushUndoSnapshot();
                    groupDragUndoPushed = true;
                }
            }
            if (groupDragOriginWorld != null && groupDragOrigPositions != null) {
                double rawWX = camera.screenToWorldX(mx, my);
                double rawWZ = camera.screenToWorldZ(mx, my);
                double gridStep = screen.gridStep();
                double step = (screen.gui().hasAltDown() || gridStep <= 0.0) ? 0.25 : gridStep;
                double deltaX = Math.round((rawWX - groupDragOriginWorld.x()) / step) * step;
                double deltaZ = Math.round((rawWZ - groupDragOriginWorld.z()) / step) * step;
                groupDragLastDelta = math.vec3d(deltaX, 0.0, deltaZ);
                session.moveNodesFromSnapshot(groupDragOrigPositions, groupDragLastDelta);
            }
            return true;
        }
        if (draggingHandle != null) {
            double wx = camera.screenToWorldX(mx, my);
            double wz = camera.screenToWorldZ(mx, my);
            TrackNode anchor = session.getNode(draggingHandle.isStart() ? draggingHandle.edge().nodeAId : draggingHandle.edge().nodeBId);
            if (anchor != null && anchor.kind != TrackNode.NodeKind.SWITCH_ROOT) {
                double dist = Math.hypot(wx - anchor.pos.x(), wz - anchor.pos.z());
                TrackSnapEngine.HandleGuideSnap hSnap = dist > 0.25 ? trackSnap.snapHandleBearing(anchor.pos.x(), anchor.pos.z(), wx, wz) : null;
                screen.setActiveHandleFeedback(hSnap, anchor.pos, dist);
                if (hSnap != null) {
                    IVec3d tip = anchor.pos.add(math.fromYaw(dist, hSnap.yaw()));
                    session.updateEdgeHandle(draggingHandle.edge(), draggingHandle.isStart(), math.vec3d(tip.x(), draggingHandle.handlePos().y(), tip.z()));
                    return true;
                }
            } else {
                screen.setActiveHandleFeedback(null, null, 0.0);
            }
            session.updateEdgeHandle(draggingHandle.edge(), draggingHandle.isStart(), math.vec3d(wx, draggingHandle.handlePos().y(), wz));
            return true;
        }
        if (draggingNodeId != null) {
            if (!draggingNodeMoved) {
                if (Math.hypot(mx - nodeDragStartMouseX, my - nodeDragStartMouseY) < 3.5) {
                    return true;
                }
                draggingNodeMoved = true;
                if (!draggingNodeUndoPushed) {
                    session.pushUndoSnapshot();
                    draggingNodeUndoPushed = true;
                }
            }
            TrackNode node = session.getNode(draggingNodeId);
            if (node != null) {
                double rawWX = camera.screenToWorldX(mx, my);
                double rawWZ = camera.screenToWorldZ(mx, my);
                double y = screen.resolveNodeDragY(node, rawWX, rawWZ);

                double weldRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());
                weldTarget = session.findNearestNodeExcluding(math.vec3d(rawWX, y, rawWZ), weldRadius, draggingNodeId);
                if (weldTarget != null) {
                    session.moveGrabbedNode(weldTarget.pos);
                } else {
                    IVec3d snapped = trackSnap.applySnaps(session, rawWX, rawWZ, y, draggingNodeId, null, screen.gridStep());
                    session.moveGrabbedNode(snapped);
                }
            }
            return true;
        }
        return false;
    }

    public boolean handleLeftRelease(TrackGraphSession session) {
        if (draggingScaleCorner != -1) {
            if (scaleUndoPushed) {
                screen.showToast(String.format("Scaled selection ×%.2f", scaleLastFactor));
            }
            resetScaleDragState();
            return true;
        }
        if (isBoxSelecting) {
            isBoxSelecting = false;
            if (Math.hypot(boxCurrX - boxStartX, boxCurrY - boxStartY) < 4.0) {
                if (!boxAdditive) {
                    session.startNewChain();
                }
            } else {
                double minSX = Math.min(boxStartX, boxCurrX);
                double maxSX = Math.max(boxStartX, boxCurrX);
                double minSY = Math.min(boxStartY, boxCurrY);
                double maxSY = Math.max(boxStartY, boxCurrY);
                List<Integer> hits = new ArrayList<>();
                for (TrackNode n : session.getNodes()) {
                    double sx = camera.worldToScreenX(n.pos.x(), n.pos.z());
                    double sy = camera.worldToScreenY(n.pos.x(), n.pos.z());
                    if (sx >= minSX && sx <= maxSX && sy >= minSY && sy <= maxSY) {
                        hits.add(n.id);
                    }
                }
                if (boxAdditive) {
                    session.addSelectedNodeIds(hits);
                } else {
                    session.setSelectedNodeIds(hits);
                }
                if (!hits.isEmpty()) {
                    screen.showToast("Selected " + session.getSelectedCount() + " node(s)");
                }
            }
            return true;
        }
        if (isGroupDragging) {
            if (!groupDragMoved) {
                if (groupDragClickedNodeId != -1 && groupDragHadMulti) {
                    session.setSelectedNodeId(groupDragClickedNodeId);
                } else if (groupDragClickedEdge != null && groupDragHadMulti) {
                    session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(groupDragClickedEdge.nodeAId, groupDragClickedEdge.nodeBId)));
                } else if (groupDragFromEmptyBox) {
                    session.startNewChain();
                }
            }
            resetGroupDragState();
            return true;
        }
        if (draggingHandle != null) {
            draggingHandle = null;
            screen.setActiveHandleFeedback(null, null, 0.0);
            return true;
        }
        if (draggingNodeId != null) {
            if (weldTarget != null) {
                session.mergeNodes(draggingNodeId, weldTarget.id);
                weldTarget = null;
            } else {
                session.dropGrabbedNode();
                if (draggingNodeWasSelected && !draggingNodeMoved) {
                    session.startNewChain();
                }
            }
            draggingNodeId = null;
            draggingNodeWasSelected = false;
            draggingNodeMoved = false;
            draggingNodeUndoPushed = false;
            return true;
        }
        return false;
    }

    public void handleRightClickOnMap(TrackGraphSession session, double mx, double my) {
        double rawWX = camera.screenToWorldX(mx, my);
        double rawWZ = camera.screenToWorldZ(mx, my);
        double y = screen.resolvePlacementY(rawWX, rawWZ, session);
        double pickRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());
        TrackNode near = session.findNearestNode(math.vec3d(rawWX, y, rawWZ), pickRadius);
        if (near != null) {
            session.setSelectedNodeId(near.id);
            if (screen.gui().hasShiftDown()) {
                session.deleteSelectedNode();
            }
        } else {
            MeasureGuideStore.HandleHit gh = MeasureGuideStore.get().findHandleHit(math.vec3d(rawWX, y, rawWZ), pickRadius);
            if (gh != null) {
                if (gh.kind() == MeasureGuideStore.HandleKind.RULER_A
                        || gh.kind() == MeasureGuideStore.HandleKind.RULER_B
                        || gh.kind() == MeasureGuideStore.HandleKind.RULER_BODY) {
                    if (MeasureGuideStore.get().removeRuler(gh.id())) {
                        screen.showToast("Removed scale guide #" + gh.id());
                    }
                } else {
                    if (MeasureGuideStore.get().removeProtractor(gh.id())) {
                        screen.showToast("Removed angle guide #" + gh.id());
                    }
                }
            } else {
                session.startNewChain();
            }
        }
    }
}
