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
import java.util.Objects;
import java.util.Set;

public final class ElevationProfileModel {
    public static final class ProfileNodeMarker {
        private final int nodeId;
        private final double s;
        private final double trackY;
        private final double groundY;
        private final double worldX;
        private final double worldZ;
        private final TrackNode.NodeKind kind;
        private final boolean selected;
        private final int screenX;
        private final int screenY;

        public ProfileNodeMarker(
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
            this.nodeId = nodeId;
            this.s = s;
            this.trackY = trackY;
            this.groundY = groundY;
            this.worldX = worldX;
            this.worldZ = worldZ;
            this.kind = kind;
            this.selected = selected;
            this.screenX = screenX;
            this.screenY = screenY;
        }

        public int nodeId() {
            return nodeId;
        }

        public double s() {
            return s;
        }

        public double trackY() {
            return trackY;
        }

        public double groundY() {
            return groundY;
        }

        public double worldX() {
            return worldX;
        }

        public double worldZ() {
            return worldZ;
        }

        public TrackNode.NodeKind kind() {
            return kind;
        }

        public boolean selected() {
            return selected;
        }

        public int screenX() {
            return screenX;
        }

        public int screenY() {
            return screenY;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProfileNodeMarker)) return false;
            ProfileNodeMarker that = (ProfileNodeMarker) o;
            return nodeId == that.nodeId
                    && Double.compare(that.s, s) == 0
                    && Double.compare(that.trackY, trackY) == 0
                    && Double.compare(that.groundY, groundY) == 0
                    && Double.compare(that.worldX, worldX) == 0
                    && Double.compare(that.worldZ, worldZ) == 0
                    && selected == that.selected
                    && screenX == that.screenX
                    && screenY == that.screenY
                    && Objects.equals(kind, that.kind);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodeId, s, trackY, groundY, worldX, worldZ, kind, selected, screenX, screenY);
        }

        @Override
        public String toString() {
            return "ProfileNodeMarker[nodeId=" + nodeId
                    + ", s=" + s
                    + ", trackY=" + trackY
                    + ", groundY=" + groundY
                    + ", worldX=" + worldX
                    + ", worldZ=" + worldZ
                    + ", kind=" + kind
                    + ", selected=" + selected
                    + ", screenX=" + screenX
                    + ", screenY=" + screenY + "]";
        }
    }

    public static final class ProfileBtn {
        private final int x0;
        private final int y0;
        private final int w;
        private final int h;
        private final String id;
        private final String label;

        public ProfileBtn(int x0, int y0, int w, int h, String id, String label) {
            this.x0 = x0;
            this.y0 = y0;
            this.w = w;
            this.h = h;
            this.id = id;
            this.label = label;
        }

        public int x0() {
            return x0;
        }

        public int y0() {
            return y0;
        }

        public int w() {
            return w;
        }

        public int h() {
            return h;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProfileBtn)) return false;
            ProfileBtn that = (ProfileBtn) o;
            return x0 == that.x0
                    && y0 == that.y0
                    && w == that.w
                    && h == that.h
                    && Objects.equals(id, that.id)
                    && Objects.equals(label, that.label);
        }

        @Override
        public int hashCode() {
            return Objects.hash(x0, y0, w, h, id, label);
        }

        @Override
        public String toString() {
            return "ProfileBtn[x0=" + x0
                    + ", y0=" + y0
                    + ", w=" + w
                    + ", h=" + h
                    + ", id=" + id
                    + ", label=" + label + "]";
        }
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
