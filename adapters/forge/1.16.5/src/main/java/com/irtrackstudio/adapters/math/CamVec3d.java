package com.irtrackstudio.adapters.math;

import cam72cam.mod.math.Vec3d;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;

import java.util.Objects;

/**
 * {@link IVec3d} wrapper backed by {@link cam72cam.mod.math.Vec3d}.
 */
public final class CamVec3d implements IVec3d {
    public static final CamVec3d ZERO = new CamVec3d(Vec3d.ZERO);

    private final Vec3d delegate;

    public CamVec3d(Vec3d delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static CamVec3d wrap(Vec3d v) {
        if (v == null) {
            return null;
        }
        return v == Vec3d.ZERO ? ZERO : new CamVec3d(v);
    }

    public Vec3d unwrap() {
        return delegate;
    }

    public static Vec3d unwrap(IVec3d v) {
        if (v == null) {
            return null;
        }
        if (v instanceof CamVec3d) {
            return ((CamVec3d) v).delegate;
        }
        return new Vec3d(v.x(), v.y(), v.z());
    }

    @Override
    public double x() {
        return delegate.x;
    }

    @Override
    public double y() {
        return delegate.y;
    }

    @Override
    public double z() {
        return delegate.z;
    }

    @Override
    public IVec3d add(double x, double y, double z) {
        return wrap(delegate.add(x, y, z));
    }

    @Override
    public IVec3d add(IVec3i other) {
        return wrap(delegate.add(CamVec3i.unwrap(other)));
    }

    @Override
    public IVec3d add(IVec3d other) {
        return wrap(delegate.add(unwrap(other)));
    }

    @Override
    public IVec3d subtract(IVec3d other) {
        return wrap(delegate.subtract(unwrap(other)));
    }

    @Override
    public IVec3d subtract(IVec3i other) {
        return wrap(delegate.subtract(CamVec3i.unwrap(other)));
    }

    @Override
    public IVec3d subtract(double x, double y, double z) {
        return wrap(delegate.subtract(x, y, z));
    }

    @Override
    public double length() {
        return delegate.length();
    }

    @Override
    public double lengthSquared() {
        return delegate.lengthSquared();
    }

    @Override
    public double distanceTo(IVec3d other) {
        return delegate.distanceTo(unwrap(other));
    }

    @Override
    public double distanceToSquared(IVec3d other) {
        return delegate.distanceToSquared(unwrap(other));
    }

    @Override
    public IVec3d scale(double value) {
        return wrap(delegate.scale(value));
    }

    @Override
    public IVec3d normalize() {
        return wrap(delegate.normalize());
    }

    @Override
    public IVec3d min(IVec3d other) {
        return wrap(delegate.min(unwrap(other)));
    }

    @Override
    public IVec3d max(IVec3d other) {
        return wrap(delegate.max(unwrap(other)));
    }

    @Override
    public double dotProduct(IVec3d other) {
        return delegate.dotProduct(unwrap(other));
    }

    @Override
    public IVec3d crossProduct(IVec3d other) {
        return wrap(delegate.crossProduct(unwrap(other)));
    }

    @Override
    public IVec3d rotateYaw(float angle) {
        return wrap(delegate.rotateYaw(angle));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CamVec3d)) {
            return false;
        }
        CamVec3d other = (CamVec3d) o;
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
