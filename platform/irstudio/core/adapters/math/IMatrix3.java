package irstudio.core.adapters.math;

/**
 * Platform-agnostic 3x3 matrix interface mirroring {@code cam72cam.mod.math.Matrix3}
 * (excluding {@code util.Matrix4} interop).
 */
public interface IMatrix3 {
    IMatrix3 copy();

    IVec3d forward();

    IVec3d right();

    IVec3d up();

    IMatrix3 setIdentity();

    IMatrix3 multiply(IMatrix3 other);

    IMatrix3 leftMultiply(IMatrix3 other);

    IMatrix3 transpose();

    IMatrix3 rotateLocal(IQuaternion q);

    IMatrix3 rotateLocal(double w, double x, double y, double z);

    IMatrix3 rotateLocal(IVec3d axis, double angleRad);

    IMatrix3 rotateLocalYaw(double angleRad);

    IMatrix3 rotateLocalPitch(double angleRad);

    IMatrix3 rotateLocalRoll(double angleRad);

    IMatrix3 rotateWorld(IQuaternion q);

    IMatrix3 rotateWorld(double w, double x, double y, double z);

    IMatrix3 rotateWorld(IVec3d axis, double angleRad);

    IMatrix3 lerp(IMatrix3 other, double t);

    IVec3d apply(IVec3d vec);

    IVec3d toEuler();

    IQuaternion toQuaternion();
}
