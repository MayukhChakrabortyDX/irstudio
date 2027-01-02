package irstudio.core.editor.map.elevation;

import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ElevationProfileModel {
    public record ProfileNodeMarker(
            int nodeId,
            double s,
            double trackY,
            double groundY,
            double worldX,
            double worldZ,
            TrackNode.NodeKind kind,
            boolean selected,
            int screenX,
            int screenY
    ) {
    }

    public record ProfileBtn(int x0, int y0, int w, int h, String id, String label) {
    }

    public boolean profileVisible = false;
    public int profX0, profY0, profW, profH;
    public int profPlotX0, profPlotY0, profPlotW, profPlotH;
    public double profMinY = 0.0, profMaxY = 10.0;
    public double profTotalLen = 0.0;
    public boolean profInteractive = false;
    public List<Integer> profActiveNodeIds = Collections.emptyList();
    public List<ProfileNodeMarker> profNodes = Collections.emptyList();
    public List<IVec3d> profSamplesWorld = Collections.emptyList();
    public List<ProfileBtn> profButtons = Collections.emptyList();
    public Integer profDraggingNodeId = null;
    public boolean profDragUndoPushed = false;
    public double profDragMinY = 0.0, profDragMaxY = 10.0;
    public boolean profDragSnappedGround = false;
    public Integer profHoveredNodeId = null;
    public IVec3d profHoverWorldPos = null;
    public int profLastClickedNodeId = -1;
    public long profLastClickMs = 0L;

    public boolean isPointInside(double mx, double my) {
        return profileVisible && StudioGuiChrome.isInsideRect(mx, my, profX0, profY0, profW, profH);
    }

    public void cancelDrag() {
        profDraggingNodeId = null;
    }

    public void clear() {
        profileVisible = false;
        profInteractive = false;
        profNodes = Collections.emptyList();
        profActiveNodeIds = Collections.emptyList();
        profSamplesWorld = Collections.emptyList();
        profButtons = Collections.emptyList();
        profHoveredNodeId = null;
        profHoverWorldPos = null;
    }

    public static List<Integer> traceProfileChain(TrackGraphSession session, int seedId, Set<Integer> allowed) {
        if (session.getNode(seedId) == null) {
            return Collections.emptyList();
        }
        ArrayDeque<Integer> deque = new ArrayDeque<>();
        Set<Integer> visited = new HashSet<>();
        deque.add(seedId);
        visited.add(seedId);

        // Walk forward from port +1
        int curr = seedId;
        int prev = -1;
        int outPort = 1;
        for (int step = 0; step < 16; step++) {
            TrackEdge nextEdge = nextEdgeFrom(session, curr, prev, outPort, visited, allowed);
            if (nextEdge == null) {
                if (step == 0) {
                    nextEdge = nextEdgeFrom(session, curr, prev, 0, visited, allowed);
                }
                if (nextEdge == null) {
                    break;
                }
            }
            int nextId = (nextEdge.nodeAId == curr) ? nextEdge.nodeBId : nextEdge.nodeAId;
            int arrPort = (nextEdge.nodeAId == nextId) ? nextEdge.portA : nextEdge.portB;
            visited.add(nextId);
            deque.addLast(nextId);
            prev = curr;
            curr = nextId;
            outPort = -arrPort;
        }

        // Walk backward from port -1
        curr = seedId;
        prev = deque.size() > 1 ? new ArrayList<>(deque).get(1) : -1;
        outPort = -1;
        for (int step = 0; step < 16; step++) {
            TrackEdge prevEdge = nextEdgeFrom(session, curr, prev, outPort, visited, allowed);
            if (prevEdge == null) {
                if (step == 0) {
                    prevEdge = nextEdgeFrom(session, curr, prev, 0, visited, allowed);
                }
                if (prevEdge == null) {
                    break;
                }
            }
            int prevId = (prevEdge.nodeAId == curr) ? prevEdge.nodeBId : prevEdge.nodeAId;
            int arrPort = (prevEdge.nodeAId == prevId) ? prevEdge.portA : prevEdge.portB;
            visited.add(prevId);
            deque.addFirst(prevId);
            prev = curr;
            curr = prevId;
            outPort = -arrPort;
        }

        return new ArrayList<>(deque);
    }

    private static TrackEdge nextEdgeFrom(
            TrackGraphSession session,
            int currId,
            int prevId,
            int port,
            Set<Integer> visited,
            Set<Integer> allowed
    ) {
        TrackEdge best = null;
        int bestScore = Integer.MAX_VALUE;
        for (TrackEdge edge : session.getEdges()) {
            boolean atA = (edge.nodeAId == currId);
            boolean atB = (edge.nodeBId == currId);
            if (!atA && !atB) {
                continue;
            }
            int otherId = atA ? edge.nodeBId : edge.nodeAId;
            if (otherId == prevId || visited.contains(otherId)) {
                continue;
            }
            if (allowed != null && !allowed.contains(otherId)) {
                continue;
            }
            if (port != 0) {
                int ePort = atA ? edge.portA : edge.portB;
                if (ePort != port) {
                    continue;
                }
            }
            int score = edge.isSwitchMain ? 0 : (edge.kind != TrackEdge.EdgeKind.SWITCH_DIVERGING ? 1 : 2);
            if (best == null || score < bestScore || (score == bestScore && edge.id < best.id)) {
                best = edge;
                bestScore = score;
            }
        }
        return best;
    }
}
