package com.irtrackstudio.adapters.rail;

import cam72cam.immersiverailroading.library.Gauge;
import irstudio.core.adapters.rail.IRailGauge;

import java.util.Objects;

/**
 * Forge 1.12.2 implementation of {@link IRailGauge} wrapping IR's {@link Gauge}.
 */
public final class ForgeRailGauge implements IRailGauge {
    private final Gauge delegate;

    public ForgeRailGauge(Gauge delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static Gauge unwrap(IRailGauge gauge) {
        if (gauge == null) {
            return Gauge.from(Gauge.STANDARD);
        }
        if (gauge instanceof ForgeRailGauge) {
            return ((ForgeRailGauge) gauge).delegate;
        }
        return Gauge.from(gauge.value());
    }

    public Gauge nativeGauge() {
        return delegate;
    }

    @Override
    public double value() {
        return delegate.value();
    }

    @Override
    public double scale() {
        return delegate.scale();
    }

    @Override
    public String name() {
        return delegate.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ForgeRailGauge)) {
            return false;
        }
        ForgeRailGauge other = (ForgeRailGauge) o;
        return delegate.equals(other.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }

    @Override
    public String toString() {
        return delegate.toString();
    }
}
