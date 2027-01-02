package irstudio.core.adapters.math;

/**
 * Platform-agnostic quaternion interface mirroring {@code cam72cam.mod.math.Quaternion}
 * (excluding {@code util.Matrix4} interop).
 */
public interface IQuaternion {
    double w();

    double x();

    double y();

    double z();

    IQuaternion inverse();

    IQuaternion normalize();

    IQuaternion multiply(IQuaternion other);

    double dotProduct(IQuaternion other);

    IVec3d toEuler();

    IMatrix3 toMatrix3();

    IVec3d apply(IVec3d vec);
}
