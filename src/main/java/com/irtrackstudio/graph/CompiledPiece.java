package com.irtrackstudio.graph;

import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.mod.math.Vec3i;

public record CompiledPiece(RailInfo info, Vec3i originPos, boolean attachToParentSwitch) {
    public CompiledPiece(RailInfo info, Vec3i originPos) {
        this(info, originPos, false);
    }
}
