package irstudio.core.adapters.rail;

import irstudio.core.adapters.math.IVec3d;

/**
 * Platform-agnostic handle for a compiled track piece descriptor.
 */
public interface IRailInfo {
    RailTrackType trackType();

    double gaugeValue();

    int length();

    IVec3d startPos();

    float startYaw();

    IVec3d startControl();

    boolean hasCustomEnd();

    IVec3d endPos();

    float endYaw();

    IVec3d endControl();

    /**
     * Temporary bridge returning the underlying native RailInfo until the net/server adapter passes.
     */
    Object nativeHandle();
}
