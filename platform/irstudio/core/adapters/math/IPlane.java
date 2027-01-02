package irstudio.core.adapters.math;

/**
 * Platform-agnostic plane interface mirroring {@code cam72cam.mod.math.Plane}.
 */
public interface IPlane {
    IVec3d normal();

    double d();

    IVec3d point();

    double distance(IVec3d point);

    IPlane flip();

    IPlane offset(IVec3d offset);
}
