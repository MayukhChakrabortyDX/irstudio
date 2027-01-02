package com.irtrackstudio.adapters.math;

import cam72cam.mod.math.Matrix3;
import irstudio.core.adapters.math.IMatrix3;
import irstudio.core.adapters.math.IQuaternion;
import irstudio.core.adapters.math.IVec3d;

import java.util.Objects;

/**
 * {@link IMatrix3} wrapper backed by {@link cam72cam.mod.math.Matrix3}.
 */
public final class CamMatrix3 implements IMatrix3 {
    private final Matrix3 delegate;

    public CamMatrix3(Matrix3 delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static CamMatrix3 wrap(Matrix3 m) {
        return m == null ? null : new CamMatrix3(m);
    }

    public Matrix3 unwrap() {
        return delegate;
    }

    public static Matrix3 unwrap(IMatrix3 m) {
        if (m == null) {
            return null;
        }
        if (m instanceof CamMatrix3) {
            return ((CamMatrix3) m).delegate;
        }
        return Matrix3.fromBasis(
                CamVec3d.unwrap(m.forward()),
                CamVec3d.unwrap(m.right()),
                CamVec3d.unwrap(m.up())
        );
    }

    private IMatrix3 wrapSelfOrNew(Matrix3 result) {
        return result == delegate ? this : wrap(result);
    }

    @Override
    public IMatrix3 copy() {
        return wrap(delegate.copy());
    }

    @Override
    public IVec3d forward() {
        return CamVec3d.wrap(delegate.forward());
    }

    @Override
    public IVec3d right() {
        return CamVec3d.wrap(delegate.right());
    }

    @Override
    public IVec3d up() {
        return CamVec3d.wrap(delegate.up());
    }

    @Override
    public IMatrix3 setIdentity() {
        return wrapSelfOrNew(delegate.setIdentity());
    }

    @Override
    public IMatrix3 multiply(IMatrix3 other) {
        return wrapSelfOrNew(delegate.multiply(unwrap(other)));
    }

    @Override
    public IMatrix3 leftMultiply(IMatrix3 other) {
        return wrapSelfOrNew(delegate.leftMultiply(unwrap(other)));
    }

    @Override
    public IMatrix3 transpose() {
        return wrapSelfOrNew(delegate.transpose());
    }

    @Override
    public IMatrix3 rotateLocal(IQuaternion q) {
        return wrapSelfOrNew(delegate.rotateLocal(CamQuaternion.unwrap(q)));
    }

    @Override
    public IMatrix3 rotateLocal(double w, double x, double y, double z) {
        return wrapSelfOrNew(delegate.rotateLocal(w, x, y, z));
    }

    @Override
    public IMatrix3 rotateLocal(IVec3d axis, double angleRad) {
        return wrapSelfOrNew(delegate.rotateLocal(CamVec3d.unwrap(axis), angleRad));
    }

    @Override
    public IMatrix3 rotateLocalYaw(double angleRad) {
        return wrapSelfOrNew(delegate.rotateLocalYaw(angleRad));
    }

    @Override
    public IMatrix3 rotateLocalPitch(double angleRad) {
        return wrapSelfOrNew(delegate.rotateLocalPitch(angleRad));
    }

    @Override
    public IMatrix3 rotateLocalRoll(double angleRad) {
        return wrapSelfOrNew(delegate.rotateLocalRoll(angleRad));
    }

    @Override
    public IMatrix3 rotateWorld(IQuaternion q) {
        return wrapSelfOrNew(delegate.rotateWorld(CamQuaternion.unwrap(q)));
    }

    @Override
    public IMatrix3 rotateWorld(double w, double x, double y, double z) {
        return wrapSelfOrNew(delegate.rotateWorld(w, x, y, z));
    }

    @Override
    public IMatrix3 rotateWorld(IVec3d axis, double angleRad) {
        return wrapSelfOrNew(delegate.rotateWorld(CamVec3d.unwrap(axis), angleRad));
    }

    @Override
    public IMatrix3 lerp(IMatrix3 other, double t) {
        return wrapSelfOrNew(delegate.lerp(unwrap(other), t));
    }

    @Override
    public IVec3d apply(IVec3d vec) {
        return CamVec3d.wrap(delegate.apply(CamVec3d.unwrap(vec)));
    }

    @Override
    public IVec3d toEuler() {
        return CamVec3d.wrap(delegate.toEuler());
    }

    @Override
    public IQuaternion toQuaternion() {
        return CamQuaternion.wrap(delegate.toQuaternion());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CamMatrix3)) {
            return false;
        }
        CamMatrix3 other = (CamMatrix3) o;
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
