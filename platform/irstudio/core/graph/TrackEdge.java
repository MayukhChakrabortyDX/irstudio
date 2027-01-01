package com.irtrackstudio.graph;

public class TrackEdge {
    public enum EdgeKind {
        STRAIGHT,
        CUSTOM,
        SWITCH_DIVERGING
    }

    public final int id;
    public final int nodeAId;
    public final int nodeBId;
    public double handleLenA;
    public double handleLenB;
    public EdgeKind kind;
    public boolean isSwitchMain = false;
    /**
     * Explicit bidirected port signs at each endpoint:
     * +1 departs along node.yaw, -1 departs along node.yaw + 180°.
     */
    public int portA;
    public int portB;
    public boolean dirty = true;
    public CompiledPiece cachedPiece;

    public TrackEdge(int id, int nodeAId, int nodeBId, double handleLenA, double handleLenB, EdgeKind kind) {
        this(id, nodeAId, nodeBId, handleLenA, handleLenB, kind, 1, -1);
    }

    public TrackEdge(int id, int nodeAId, int nodeBId, double handleLenA, double handleLenB, EdgeKind kind, int portA, int portB) {
        this.id = id;
        this.nodeAId = nodeAId;
        this.nodeBId = nodeBId;
        this.handleLenA = handleLenA;
        this.handleLenB = handleLenB;
        this.kind = kind;
        this.portA = portA >= 0 ? 1 : -1;
        this.portB = portB >= 0 ? 1 : -1;
    }

    public float departureYawAtA(TrackNode a) {
        return portA >= 0 ? a.yaw : TrackNode.normalizeYaw(a.yaw + 180f);
    }

    public float departureYawAtB(TrackNode b) {
        return portB >= 0 ? b.yaw : TrackNode.normalizeYaw(b.yaw + 180f);
    }

    public int portAt(int nodeId) {
        return nodeId == nodeAId ? portA : portB;
    }

    public int otherNodeId(int nodeId) {
        return nodeId == nodeAId ? nodeBId : nodeAId;
    }

    public void setPortAt(int nodeId, int port) {
        int normalized = port >= 0 ? 1 : -1;
        if (nodeId == nodeAId) {
            this.portA = normalized;
        } else if (nodeId == nodeBId) {
            this.portB = normalized;
        }
    }
}
