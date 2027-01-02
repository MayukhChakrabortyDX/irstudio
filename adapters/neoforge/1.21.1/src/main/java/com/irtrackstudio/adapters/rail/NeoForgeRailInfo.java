package com.irtrackstudio.adapters.rail;

import cam72cam.immersiverailroading.util.RailInfo;
import com.irtrackstudio.adapters.math.CamVec3d;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.rail.IRailInfo;
import irstudio.core.adapters.rail.RailTrackType;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IRailInfo} wrapping IR's {@link RailInfo}.
 */
public final class NeoForgeRailInfo implements IRailInfo {
    private final RailInfo delegate;

    public NeoForgeRailInfo(RailInfo delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public RailTrackType trackType() {
        if (delegate.settings.type == null) {
            return RailTrackType.CUSTOM;
        }
        return switch (delegate.settings.type) {
            case STRAIGHT -> RailTrackType.STRAIGHT;
            case SWITCH -> RailTrackType.SWITCH;
            default -> RailTrackType.CUSTOM;
        };
    }

    @Override
    public double gaugeValue() {
        return delegate.settings.gauge.value();
    }

    @Override
    public int length() {
        return delegate.settings.length;
    }

    @Override
    public IVec3d startPos() {
        return CamVec3d.wrap(delegate.placementInfo.placementPosition);
    }

    @Override
    public float startYaw() {
        return delegate.placementInfo.yaw;
    }

    @Override
    public IVec3d startControl() {
        return CamVec3d.wrap(delegate.placementInfo.control);
    }

    @Override
    public boolean hasCustomEnd() {
        return delegate.customInfo != null && delegate.customInfo.placementPosition != null;
    }

    @Override
    public IVec3d endPos() {
        return hasCustomEnd() ? CamVec3d.wrap(delegate.customInfo.placementPosition) : null;
    }

    @Override
    public float endYaw() {
        return delegate.customInfo != null ? delegate.customInfo.yaw : 0f;
    }

    @Override
    public IVec3d endControl() {
        return delegate.customInfo != null ? CamVec3d.wrap(delegate.customInfo.control) : null;
    }

    @Override
    public Object nativeHandle() {
        return delegate;
    }
}
