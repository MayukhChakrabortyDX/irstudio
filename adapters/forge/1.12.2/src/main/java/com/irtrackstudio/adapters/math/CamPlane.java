package com.irtrackstudio.adapters.math;

import cam72cam.mod.math.Plane;
import irstudio.core.adapters.math.IPlane;
import irstudio.core.adapters.math.IVec3d;

import java.util.Objects;

/**
 * {@link IPlane} wrapper backed by {@link cam72cam.mod.math.Plane}.
 */
public final class CamPlane implements IPlane {
    private final Plane delegate;

    public CamPlane(Plane delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static CamPlane wrap(Plane p) {
        return p == null ? null : new CamPlane(p);
    }

    public Plane unwrap() {
        return delegate;
    }

    public static Plane unwrap(IPlane p) {
        if (p == null) {
            return null;
        }
        if (p instanceof CamPlane) {
            return ((CamPlane) p).delegate;
        }
        return new Plane(CamVec3d.unwrap(p.normal()), p.d());
    }

    @Override
    public IVec3d normal() {
        return CamVec3d.wrap(delegate.normal);
    }

    @Override
    public double d() {
        return delegate.d;
    }

    @Override
    public IVec3d point() {
        return CamVec3d.wrap(delegate.point);
    }

    @Override
    public double distance(IVec3d point) {
        return delegate.distance(CamVec3d.unwrap(point));
    }

    @Override
    public IPlane flip() {
        return wrap(delegate.flip());
    }

    @Override
    public IPlane offset(IVec3d offset) {
        return wrap(delegate.offset(CamVec3d.unwrap(offset)));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CamPlane)) {
            return false;
        }
        CamPlane other = (CamPlane) o;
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
