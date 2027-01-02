package irstudio.core.adapters.math;

/**
 * Entry-point adapter interface combining math constants, factories, static constructors
 * for {@code cam72cam.mod.math.*}, and {@code cam72cam.immersiverailroading.util.VecUtil} helpers.
 */
public interface IMathAdapter {
    // --- Vec3d ---
    IVec3d vec3dZero();

    IVec3d vec3d(double x, double y, double z);

    IVec3d vec3d(IVec3i vec);

    // --- Vec3i ---
    IVec3i vec3iZero();

    IVec3i vec3i(int x, int y, int z);

    IVec3i vec3i(double x, double y, double z);

    IVec3i vec3i(IVec3d vec);

    IVec3i vec3i(long serialized);

    // --- Matrix3 ---
    IVec3d matrix3Forward();

    IVec3d matrix3Right();

    IVec3d matrix3Up();

    IMatrix3 matrix3Identity();

    IMatrix3 matrix3(
            double m00, double m01, double m02,
            double m10, double m11, double m12,
            double m20, double m21, double m22
    );

    IMatrix3 matrix3FromBasis(IVec3d forward, IVec3d up);

    IMatrix3 matrix3FromBasis(IVec3d forward, IVec3d right, IVec3d up);

    IMatrix3 matrix3FromEuler(double pitch, double yaw, double roll);

    IMatrix3 matrix3FromAxisAndAngle(IVec3d axis, double angleRad);

    IMatrix3 matrix3FromXRot(double angleRad);

    IMatrix3 matrix3FromYRot(double angleRad);

    IMatrix3 matrix3FromZRot(double angleRad);

    // --- Plane ---
    IPlane plane(IVec3d normal, double d);

    IPlane plane(IVec3d normal, IVec3d point);

    // --- Quaternion ---
    IQuaternion quaternionIdentity();

    IQuaternion quaternionOf(double w, double x, double y, double z);

    IQuaternion quaternionTrusted(double w, double x, double y, double z);

    IQuaternion quaternionFromAxisAndAngle(IVec3d axis, double angleRad);

    IQuaternion quaternionFromEuler(double pitch, double yaw, double roll);

    IQuaternion quaternionFromBasis(IVec3d forward, IVec3d right, IVec3d up);

    IQuaternion quaternionFromAtoB(IVec3d a, IVec3d b);

    IQuaternion quaternionLerp(IQuaternion a, IQuaternion b, double t);

    // --- Rotation ---
    default MathRotation rotationFrom(MathFacing facing) {
        return MathRotation.from(facing);
    }

    // --- VecUtil (mirroring cam72cam.immersiverailroading.util.VecUtil) ---
    IVec3d fromYaw(double distance, float yaw);

    float toYaw(IVec3d delta);

    IVec3d rotateYaw(IVec3d pos, float yaw);

    IVec3d rotatePitch(IVec3d pos, float pitch);

    IVec3d fromWrongYaw(double distance, float yaw);

    float toWrongYaw(IVec3d delta);

    float toPitch(IVec3d delta);

    IVec3d rotateWrongYaw(IVec3d pos, float yaw);

    IVec3d fromWrongYawPitch(float distance, float yaw, float pitch);

    IVec3d between(IVec3d front, IVec3d rear);
}
