package irstudio.core.net;

import cam72cam.mod.math.Vec3i;
import cam72cam.mod.net.Packet;
import cam72cam.mod.serialization.TagField;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.graph.TrackGraphSession;

public class BuildResultPacket extends Packet {
    @TagField("success")
    private boolean success;

    @TagField("hasBlockedPos")
    private boolean hasBlockedPos;

    @TagField("blockedPos")
    private Vec3i blockedPos = Vec3i.ZERO;

    public BuildResultPacket() {
    }

    public BuildResultPacket(boolean success) {
        this.success = success;
        this.hasBlockedPos = false;
        this.blockedPos = Vec3i.ZERO;
    }

    public BuildResultPacket(boolean success, Vec3i blockedPos) {
        this.success = success;
        this.hasBlockedPos = (blockedPos != null);
        this.blockedPos = (blockedPos != null) ? blockedPos : Vec3i.ZERO;
    }

    @Override
    protected void handle() {
        TrackGraphSession session = TrackGraphSession.get();
        session.setCommitInFlight(false);
        if (success) {
            session.clear();
            MapRegionCache.get().markLoadedChunksForRefresh();
        } else {
            session.setLastBlockedOrigin(hasBlockedPos ? session.math().vec3i(blockedPos.x, blockedPos.y, blockedPos.z) : null);
        }
    }
}
