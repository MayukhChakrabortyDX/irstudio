package com.irtrackstudio.adapters.math;

import cam72cam.mod.math.Quaternion;
import irstudio.core.adapters.math.IMatrix3;
import irstudio.core.adapters.math.IQuaternion;
import irstudio.core.adapters.math.IVec3d;

import java.util.Objects;

/**
 * {@link IQuaternion} wrapper backed by {@link cam72cam.mod.math.Quaternion}.
 */
public final class CamQuaternion implements IQuaternion {
    public static final CamQuaternion IDENTITY = new CamQuaternion(Quaternion.IDENTITY);

    private final Quaternion delegate;

    public CamQuaternion(Quaternion delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static CamQuaternion wrap(Quaternion q) {
        if (q == null) {
            return null;
        }
        return q == Quaternion.IDENTITY ? IDENTITY : new CamQuaternion(q);
    }

    public Quaternion unwrap() {
        return delegate;
    }

    public static Quaternion unwrap(IQuaternion q) {
        if (q == null) {
            return null;
        }
        if (q instanceof CamQuaternion) {
            return ((CamQuaternion) q).delegate;
        }
        return Quaternion.trusted(q.w(), q.x(), q.y(), q.z());
    }

    @Override
    public double w() {
        return delegate.w;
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
    public IQuaternion inverse() {
        return wrap(delegate.inverse());
    }

    @Override
    public IQuaternion normalize() {
        return wrap(delegate.normalize());
    }

    @Override
    public IQuaternion multiply(IQuaternion other) {
        return wrap(delegate.multiply(unwrap(other)));
    }

    @Override
    public double dotProduct(IQuaternion other) {
        return delegate.dotProduct(unwrap(other));
    }

    @Override
    public IVec3d toEuler() {
        return CamVec3d.wrap(delegate.toEuler());
    }

    @Override
    public IMatrix3 toMatrix3() {
        return CamMatrix3.wrap(delegate.toMatrix3());
    }

    @Override
    public IVec3d apply(IVec3d vec) {
        return CamVec3d.wrap(delegate.apply(CamVec3d.unwrap(vec)));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CamQuaternion)) {
            return false;
        }
        CamQuaternion other = (CamQuaternion) o;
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
