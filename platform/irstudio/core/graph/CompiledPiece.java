package irstudio.core.graph;

import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.rail.IRailInfo;

public record CompiledPiece(IRailInfo info, IVec3i originPos, boolean attachToParentSwitch) {
    public CompiledPiece(IRailInfo info, IVec3i originPos) {
        this(info, originPos, false);
    }
}
