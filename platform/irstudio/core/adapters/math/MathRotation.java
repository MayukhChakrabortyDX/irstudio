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
        switch (facing) {
            case NORTH: return NONE;
            case EAST: return CLOCKWISE_90;
            case SOUTH: return CLOCKWISE_180;
            case WEST: return COUNTERCLOCKWISE_90;
            default: return NONE;
        }
    }
}
