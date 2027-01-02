package com.irtrackstudio.adapters.rail;

import cam72cam.immersiverailroading.registry.TrackDefinition;
import irstudio.core.adapters.rail.IRailDefinition;

import java.util.Objects;

/**
 * Forge 1.12.2 implementation of {@link IRailDefinition} wrapping IR's {@link TrackDefinition}.
 */
public final class ForgeRailDefinition implements IRailDefinition {
    private final TrackDefinition delegate;

    public ForgeRailDefinition(TrackDefinition delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public TrackDefinition unwrap() {
        return delegate;
    }

    @Override
    public String id() {
        return delegate.trackID;
    }

    @Override
    public String name() {
        return delegate.name;
    }

    @Override
    public String packName() {
        return delegate.packName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ForgeRailDefinition)) {
            return false;
        }
        ForgeRailDefinition other = (ForgeRailDefinition) o;
        return Objects.equals(delegate.trackID, other.delegate.trackID);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(delegate.trackID);
    }
}
