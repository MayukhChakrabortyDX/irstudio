package irstudio.core.adapters.math;

/**
 * Platform-agnostic rotation enum mirroring {@code cam72cam.mod.math.Rotation}.
 */
public enum MathRotation {
    NONE,
    CLOCKWISE_90,
    CLOCKWISE_180,
    COUNTERCLOCKWISE_90;

    public static MathRotation from(MathFacing facing) {
        if (facing == null) {
            return NONE;
        }
        return switch (facing) {
            case NORTH -> NONE;
            case EAST -> CLOCKWISE_90;
            case SOUTH -> CLOCKWISE_180;
            case WEST -> COUNTERCLOCKWISE_90;
            default -> NONE;
        };
    }
}
