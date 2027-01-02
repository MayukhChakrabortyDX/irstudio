package com.irtrackstudio.adapters.math;

import cam72cam.immersiverailroading.util.VecUtil;
import cam72cam.mod.math.Matrix3;
import cam72cam.mod.math.Plane;
import cam72cam.mod.math.Quaternion;
import cam72cam.mod.math.Vec3d;
import cam72cam.mod.math.Vec3i;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IMatrix3;
import irstudio.core.adapters.math.IPlane;
import irstudio.core.adapters.math.IQuaternion;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;

/**
 * NeoForge 1.21.1 implementation of {@link IMathAdapter} backed by
 * {@code cam72cam.mod.math.*} and {@code cam72cam.immersiverailroading.util.VecUtil}.
 */
public final class NeoForgeMathAdapter implements IMathAdapter {
    public static final NeoForgeMathAdapter INSTANCE = new NeoForgeMathAdapter();

    private static final IVec3d MATRIX3_FORWARD = CamVec3d.wrap(Matrix3.FORWARD);
    private static final IVec3d MATRIX3_RIGHT = CamVec3d.wrap(Matrix3.RIGHT);
    private static final IVec3d MATRIX3_UP = CamVec3d.wrap(Matrix3.UP);

    private NeoForgeMathAdapter() {
    }

    // --- Vec3d ---
    @Override
    public IVec3d vec3dZero() {
        return CamVec3d.ZERO;
    }

    @Override
    public IVec3d vec3d(double x, double y, double z) {
        return new CamVec3d(new Vec3d(x, y, z));
    }

    @Override
    public IVec3d vec3d(IVec3i vec) {
        return new CamVec3d(new Vec3d(CamVec3i.unwrap(vec)));
    }

    // --- Vec3i ---
    @Override
    public IVec3i vec3iZero() {
        return CamVec3i.ZERO;
    }

    @Override
    public IVec3i vec3i(int x, int y, int z) {
        return new CamVec3i(new Vec3i(x, y, z));
    }

    @Override
    public IVec3i vec3i(double x, double y, double z) {
        return new CamVec3i(new Vec3i(x, y, z));
    }

    @Override
    public IVec3i vec3i(IVec3d vec) {
        return new CamVec3i(new Vec3i(CamVec3d.unwrap(vec)));
    }

    @Override
    public IVec3i vec3i(long serialized) {
        return new CamVec3i(new Vec3i(serialized));
    }

    // --- Matrix3 ---
    @Override
    public IVec3d matrix3Forward() {
        return MATRIX3_FORWARD;
    }

    @Override
    public IVec3d matrix3Right() {
        return MATRIX3_RIGHT;
    }

    @Override
    public IVec3d matrix3Up() {
        return MATRIX3_UP;
    }

    @Override
    public IMatrix3 matrix3Identity() {
        return new CamMatrix3(new Matrix3());
    }

    @Override
    public IMatrix3 matrix3(
            double m00, double m01, double m02,
            double m10, double m11, double m12,
            double m20, double m21, double m22
    ) {
        return new CamMatrix3(new Matrix3(m00, m01, m02, m10, m11, m12, m20, m21, m22));
    }

    @Override
    public IMatrix3 matrix3FromBasis(IVec3d forward, IVec3d up) {
        return CamMatrix3.wrap(Matrix3.fromBasis(CamVec3d.unwrap(forward), CamVec3d.unwrap(up)));
    }

    @Override
    public IMatrix3 matrix3FromBasis(IVec3d forward, IVec3d right, IVec3d up) {
        return CamMatrix3.wrap(Matrix3.fromBasis(
                CamVec3d.unwrap(forward),
                CamVec3d.unwrap(right),
                CamVec3d.unwrap(up)
        ));
    }

    @Override
    public IMatrix3 matrix3FromEuler(double pitch, double yaw, double roll) {
        return CamMatrix3.wrap(Matrix3.fromEuler(pitch, yaw, roll));
    }

    @Override
    public IMatrix3 matrix3FromAxisAndAngle(IVec3d axis, double angleRad) {
        return CamMatrix3.wrap(Matrix3.fromAxisAndAngle(CamVec3d.unwrap(axis), angleRad));
    }

    @Override
    public IMatrix3 matrix3FromXRot(double angleRad) {
        return CamMatrix3.wrap(Matrix3.fromXRot(angleRad));
    }

    @Override
    public IMatrix3 matrix3FromYRot(double angleRad) {
        return CamMatrix3.wrap(Matrix3.fromYRot(angleRad));
    }

    @Override
    public IMatrix3 matrix3FromZRot(double angleRad) {
        return CamMatrix3.wrap(Matrix3.fromZRot(angleRad));
    }

    // --- Plane ---
    @Override
    public IPlane plane(IVec3d normal, double d) {
        return new CamPlane(new Plane(CamVec3d.unwrap(normal), d));
    }

    @Override
    public IPlane plane(IVec3d normal, IVec3d point) {
        return new CamPlane(new Plane(CamVec3d.unwrap(normal), CamVec3d.unwrap(point)));
    }

    // --- Quaternion ---
    @Override
    public IQuaternion quaternionIdentity() {
        return CamQuaternion.IDENTITY;
    }

    @Override
    public IQuaternion quaternionOf(double w, double x, double y, double z) {
        return CamQuaternion.wrap(Quaternion.of(w, x, y, z));
    }

    @Override
    public IQuaternion quaternionTrusted(double w, double x, double y, double z) {
        return CamQuaternion.wrap(Quaternion.trusted(w, x, y, z));
    }

    @Override
    public IQuaternion quaternionFromAxisAndAngle(IVec3d axis, double angleRad) {
        return CamQuaternion.wrap(Quaternion.fromAxisAndAngle(CamVec3d.unwrap(axis), angleRad));
    }

    @Override
    public IQuaternion quaternionFromEuler(double pitch, double yaw, double roll) {
        return CamQuaternion.wrap(Quaternion.fromEuler(pitch, yaw, roll));
    }

    @Override
    public IQuaternion quaternionFromBasis(IVec3d forward, IVec3d right, IVec3d up) {
        return CamQuaternion.wrap(Quaternion.fromBasis(
                CamVec3d.unwrap(forward),
                CamVec3d.unwrap(right),
                CamVec3d.unwrap(up)
        ));
    }

    @Override
    public IQuaternion quaternionFromAtoB(IVec3d a, IVec3d b) {
        return CamQuaternion.wrap(Quaternion.fromAtoB(CamVec3d.unwrap(a), CamVec3d.unwrap(b)));
    }

    @Override
    public IQuaternion quaternionLerp(IQuaternion a, IQuaternion b, double t) {
        return CamQuaternion.wrap(Quaternion.lerp(CamQuaternion.unwrap(a), CamQuaternion.unwrap(b), t));
    }

    // --- VecUtil ---
    @Override
    public IVec3d fromYaw(double distance, float yaw) {
        return CamVec3d.wrap(VecUtil.fromYaw(distance, yaw));
    }

    @Override
    public float toYaw(IVec3d delta) {
        return VecUtil.toYaw(CamVec3d.unwrap(delta));
    }

    @Override
    public IVec3d rotateYaw(IVec3d pos, float yaw) {
        return CamVec3d.wrap(VecUtil.rotateYaw(CamVec3d.unwrap(pos), yaw));
    }

    @Override
    public IVec3d rotatePitch(IVec3d pos, float pitch) {
        return CamVec3d.wrap(VecUtil.rotatePitch(CamVec3d.unwrap(pos), pitch));
    }

    @Override
    public IVec3d fromWrongYaw(double distance, float yaw) {
        return CamVec3d.wrap(VecUtil.fromWrongYaw(distance, yaw));
    }

    @Override
    public float toWrongYaw(IVec3d delta) {
        return VecUtil.toWrongYaw(CamVec3d.unwrap(delta));
    }

    @Override
    public float toPitch(IVec3d delta) {
        return VecUtil.toPitch(CamVec3d.unwrap(delta));
    }

    @Override
    public IVec3d rotateWrongYaw(IVec3d pos, float yaw) {
        return CamVec3d.wrap(VecUtil.rotateWrongYaw(CamVec3d.unwrap(pos), yaw));
    }

    @Override
    public IVec3d fromWrongYawPitch(float distance, float yaw, float pitch) {
        return CamVec3d.wrap(VecUtil.fromWrongYawPitch(distance, yaw, pitch));
    }

    @Override
    public IVec3d between(IVec3d front, IVec3d rear) {
        return CamVec3d.wrap(VecUtil.between(CamVec3d.unwrap(front), CamVec3d.unwrap(rear)));
    }
}
