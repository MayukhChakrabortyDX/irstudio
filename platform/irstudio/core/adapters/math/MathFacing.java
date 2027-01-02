package irstudio.core.adapters.math;

/**
 * Platform-agnostic facing enum mirroring {@code cam72cam.mod.util.Facing}
 * for use by {@link IVec3i} and {@link MathRotation}.
 */
public enum MathFacing {
    DOWN(0, -1, 0, 0f),
    UP(0, 1, 0, 0f),
    NORTH(0, 0, -1, 180f),
    SOUTH(0, 0, 1, 0f),
    WEST(-1, 0, 0, 90f),
    EAST(1, 0, 0, 270f);

    public static final MathFacing[] HORIZONTALS = {NORTH, EAST, SOUTH, WEST};

    private final int xMultiplier;
    private final int yMultiplier;
    private final int zMultiplier;
    private final float angle;

    MathFacing(int xMultiplier, int yMultiplier, int zMultiplier, float angle) {
        this.xMultiplier = xMultiplier;
        this.yMultiplier = yMultiplier;
        this.zMultiplier = zMultiplier;
        this.angle = angle;
    }

    public MathFacing getOpposite() {
        return switch (this) {
            case DOWN -> UP;
            case UP -> DOWN;
            case NORTH -> SOUTH;
            case SOUTH -> NORTH;
            case WEST -> EAST;
            case EAST -> WEST;
        };
    }

    public MathFacing rotate(MathRotation rotation) {
        if (rotation == null || this == UP || this == DOWN) {
            return this;
        }
        return switch (rotation) {
            case NONE -> this;
            case CLOCKWISE_90 -> switch (this) {
                case NORTH -> EAST;
                case EAST -> SOUTH;
                case SOUTH -> WEST;
                case WEST -> NORTH;
                default -> this;
            };
            case CLOCKWISE_180 -> getOpposite();
            case COUNTERCLOCKWISE_90 -> switch (this) {
                case NORTH -> WEST;
                case WEST -> SOUTH;
                case SOUTH -> EAST;
                case EAST -> NORTH;
                default -> this;
            };
        };
    }

    public float getAngle() {
        return angle;
    }

    public int getXMultiplier() {
        return xMultiplier;
    }

    public int getYMultiplier() {
        return yMultiplier;
    }

    public int getZMultiplier() {
        return zMultiplier;
    }
}
