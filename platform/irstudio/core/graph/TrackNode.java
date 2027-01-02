package irstudio.core.graph;

import irstudio.core.adapters.math.IVec3d;

public class TrackNode {
    public enum NodeKind {
        ENDPOINT,
        WAYPOINT,
        SWITCH_ROOT
    }

    public final int id;
    public IVec3d pos;
    public float yaw;
    public NodeKind kind;
    public boolean yawManuallySet = false;

    public TrackNode(int id, IVec3d pos, float yaw, NodeKind kind) {
        this.id = id;
        this.pos = pos;
        this.yaw = normalizeYaw(yaw);
        this.kind = kind;
    }

    public static float normalizeYaw(float yaw) {
        return ((yaw % 360f) + 360f) % 360f;
    }
}
