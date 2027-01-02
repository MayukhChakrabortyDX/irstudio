package irstudio.core.graph;

import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.rail.IRailInfo;

import java.util.Objects;

public final class CompiledPiece {
    private final IRailInfo info;
    private final IVec3i originPos;
    private final boolean attachToParentSwitch;

    public CompiledPiece(IRailInfo info, IVec3i originPos, boolean attachToParentSwitch) {
        this.info = info;
        this.originPos = originPos;
        this.attachToParentSwitch = attachToParentSwitch;
    }

    public CompiledPiece(IRailInfo info, IVec3i originPos) {
        this(info, originPos, false);
    }

    public IRailInfo info() {
        return info;
    }

    public IVec3i originPos() {
        return originPos;
    }

    public boolean attachToParentSwitch() {
        return attachToParentSwitch;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CompiledPiece)) return false;
        CompiledPiece that = (CompiledPiece) o;
        return attachToParentSwitch == that.attachToParentSwitch
                && Objects.equals(info, that.info)
                && Objects.equals(originPos, that.originPos);
    }

    @Override
    public int hashCode() {
        return Objects.hash(info, originPos, attachToParentSwitch);
    }

    @Override
    public String toString() {
        return "CompiledPiece[info=" + info
                + ", originPos=" + originPos
                + ", attachToParentSwitch=" + attachToParentSwitch + "]";
    }
}
