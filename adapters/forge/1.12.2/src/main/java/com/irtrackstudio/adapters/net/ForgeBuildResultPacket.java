package com.irtrackstudio.adapters.net;

import cam72cam.mod.math.Vec3i;
import cam72cam.mod.net.Packet;
import cam72cam.mod.serialization.TagField;
import com.irtrackstudio.adapters.math.ForgeMathAdapter;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.net.BuildResultHandler;

public class ForgeBuildResultPacket extends Packet {
    @TagField("success")
    private boolean success;

    @TagField("hasBlockedPos")
    private boolean hasBlockedPos;

    @TagField("blockedPos")
    private Vec3i blockedPos = Vec3i.ZERO;

    public ForgeBuildResultPacket() {
    }

    public ForgeBuildResultPacket(boolean success) {
        this.success = success;
        this.hasBlockedPos = false;
        this.blockedPos = Vec3i.ZERO;
    }

    public ForgeBuildResultPacket(boolean success, IVec3i blockedPos) {
        this.success = success;
        this.hasBlockedPos = (blockedPos != null);
        this.blockedPos = (blockedPos != null)
                ? new Vec3i(blockedPos.x(), blockedPos.y(), blockedPos.z())
                : Vec3i.ZERO;
    }

    @Override
    protected void handle() {
        BuildResultHandler.onBuildResult(
                success,
                hasBlockedPos ? ForgeMathAdapter.INSTANCE.vec3i(blockedPos.x, blockedPos.y, blockedPos.z) : null
        );
    }
}
