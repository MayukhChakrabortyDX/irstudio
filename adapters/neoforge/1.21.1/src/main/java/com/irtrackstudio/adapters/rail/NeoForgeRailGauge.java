package com.irtrackstudio.adapters.rail;

import cam72cam.immersiverailroading.library.Gauge;
import irstudio.core.adapters.rail.IRailGauge;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IRailGauge} wrapping IR's {@link Gauge}.
 */
public final class NeoForgeRailGauge implements IRailGauge {
    private final Gauge delegate;

    public NeoForgeRailGauge(Gauge delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static Gauge unwrap(IRailGauge gauge) {
        if (gauge == null) {
            return Gauge.from(Gauge.STANDARD);
        }
        if (gauge instanceof NeoForgeRailGauge nf) {
            return nf.delegate;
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
        if (!(o instanceof NeoForgeRailGauge other)) {
            return false;
        }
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
