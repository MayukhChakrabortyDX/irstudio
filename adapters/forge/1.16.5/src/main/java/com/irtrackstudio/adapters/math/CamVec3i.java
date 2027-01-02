package com.irtrackstudio.adapters.math;

import cam72cam.mod.math.Rotation;
import cam72cam.mod.math.Vec3i;
import cam72cam.mod.util.Facing;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.math.MathFacing;
import irstudio.core.adapters.math.MathRotation;

import java.util.Objects;

/**
 * {@link IVec3i} wrapper backed by {@link cam72cam.mod.math.Vec3i}.
 */
public final class CamVec3i implements IVec3i {
    public static final CamVec3i ZERO = new CamVec3i(Vec3i.ZERO);

    private final Vec3i delegate;

    public CamVec3i(Vec3i delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static CamVec3i wrap(Vec3i v) {
        if (v == null) {
            return null;
        }
        return v == Vec3i.ZERO ? ZERO : new CamVec3i(v);
    }

    public Vec3i unwrap() {
        return delegate;
    }

    public static Vec3i unwrap(IVec3i v) {
        if (v == null) {
            return null;
        }
        if (v instanceof CamVec3i) {
            return ((CamVec3i) v).delegate;
        }
        return new Vec3i(v.x(), v.y(), v.z());
    }

    public static Facing toCamFacing(MathFacing facing) {
        if (facing == null) {
            return null;
        }
        switch (facing) {
            case DOWN:
                return Facing.DOWN;
            case UP:
                return Facing.UP;
            case NORTH:
                return Facing.NORTH;
            case SOUTH:
                return Facing.SOUTH;
            case WEST:
                return Facing.WEST;
            case EAST:
                return Facing.EAST;
            default:
                throw new IllegalArgumentException("Unknown MathFacing: " + facing);
        }
    }

    public static Rotation toCamRotation(MathRotation rotation) {
        if (rotation == null) {
            return Rotation.NONE;
        }
        switch (rotation) {
            case NONE:
                return Rotation.NONE;
            case CLOCKWISE_90:
                return Rotation.CLOCKWISE_90;
            case CLOCKWISE_180:
                return Rotation.CLOCKWISE_180;
            case COUNTERCLOCKWISE_90:
                return Rotation.COUNTERCLOCKWISE_90;
            default:
                return Rotation.NONE;
        }
    }

    @Override
    public int x() {
        return delegate.x;
    }

    @Override
    public int y() {
        return delegate.y;
    }

    @Override
    public int z() {
        return delegate.z;
    }

    @Override
    public IVec3i offset(MathFacing facing, int n) {
        return wrap(delegate.offset(toCamFacing(facing), n));
    }

    @Override
    public IVec3i offset(MathFacing facing) {
        return wrap(delegate.offset(toCamFacing(facing)));
    }

    @Override
    public IVec3i up() {
        return wrap(delegate.up());
    }

    @Override
    public IVec3i down() {
        return wrap(delegate.down());
    }

    @Override
    public IVec3i north() {
        return wrap(delegate.north());
    }

    @Override
    public IVec3i east() {
        return wrap(delegate.east());
    }

    @Override
    public IVec3i south() {
        return wrap(delegate.south());
    }

    @Override
    public IVec3i west() {
        return wrap(delegate.west());
    }

    @Override
    public IVec3i up(int n) {
        return wrap(delegate.up(n));
    }

    @Override
    public IVec3i down(int n) {
        return wrap(delegate.down(n));
    }

    @Override
    public IVec3i north(int n) {
        return wrap(delegate.north(n));
    }

    @Override
    public IVec3i east(int n) {
        return wrap(delegate.east(n));
    }

    @Override
    public IVec3i south(int n) {
        return wrap(delegate.south(n));
    }

    @Override
    public IVec3i west(int n) {
        return wrap(delegate.west(n));
    }

    @Override
    public IVec3i add(int x, int y, int z) {
        return wrap(delegate.add(x, y, z));
    }

    @Override
    public IVec3i add(IVec3i other) {
        return wrap(delegate.add(unwrap(other)));
    }

    @Override
    public IVec3i subtract(int x, int y, int z) {
        return wrap(delegate.subtract(x, y, z));
    }

    @Override
    public IVec3i subtract(IVec3i other) {
        return wrap(delegate.subtract(unwrap(other)));
    }

    @Override
    public long toLong() {
        return delegate.toLong();
    }

    @Override
    public IVec3i rotate(MathRotation rotation) {
        return wrap(delegate.rotate(toCamRotation(rotation)));
    }

    @Override
    public IVec3d toChunkMin() {
        return CamVec3d.wrap(delegate.toChunkMin());
    }

    @Override
    public IVec3d toChunkMax() {
        return CamVec3d.wrap(delegate.toChunkMax());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CamVec3i)) {
            return false;
        }
        CamVec3i other = (CamVec3i) o;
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
