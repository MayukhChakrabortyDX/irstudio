package irstudio.core.adapters.math;

/**
 * Platform-agnostic 3D integer vector interface mirroring {@code cam72cam.mod.math.Vec3i}
 * (excluding Minecraft-specific {@code internal()}).
 */
public interface IVec3i {
    int x();

    int y();

    int z();

    IVec3i offset(MathFacing facing, int n);

    IVec3i offset(MathFacing facing);

    IVec3i up();

    IVec3i down();

    IVec3i north();

    IVec3i east();

    IVec3i south();

    IVec3i west();

    IVec3i up(int n);

    IVec3i down(int n);

    IVec3i north(int n);

    IVec3i east(int n);

    IVec3i south(int n);

    IVec3i west(int n);

    IVec3i add(int x, int y, int z);

    IVec3i add(IVec3i other);

    IVec3i subtract(int x, int y, int z);

    IVec3i subtract(IVec3i other);

    long toLong();

    IVec3i rotate(MathRotation rotation);

    IVec3d toChunkMin();

    IVec3d toChunkMax();
}
