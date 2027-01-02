package irstudio.core.adapters.math;

/**
 * Platform-agnostic 3D double vector interface mirroring {@code cam72cam.mod.math.Vec3d}
 * (excluding Minecraft-specific {@code internal()}).
 */
public interface IVec3d {
    double x();

    double y();

    double z();

    IVec3d add(double x, double y, double z);

    IVec3d add(IVec3i other);

    IVec3d add(IVec3d other);

    IVec3d subtract(IVec3d other);

    IVec3d subtract(IVec3i other);

    IVec3d subtract(double x, double y, double z);

    double length();

    double lengthSquared();

    double distanceTo(IVec3d other);

    double distanceToSquared(IVec3d other);

    IVec3d scale(double value);

    IVec3d normalize();

    IVec3d min(IVec3d other);

    IVec3d max(IVec3d other);

    double dotProduct(IVec3d other);

    IVec3d crossProduct(IVec3d other);

    IVec3d rotateYaw(float angle);
}
