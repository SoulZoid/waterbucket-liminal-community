package dev.waterbucket.liminal.generation;

/** Continuous profiles sampled by the native mesh and by the movement shapes. */
public final class ArchitecturalProfiles {
    public static final int SLICES = 16;
    public static final int CURVE_BLOCKS = 3;
    public static final int RAMP_BLOCKS = 8;
    private static final Surface[] CURVE = {
        Surface.CURVE_ONE, Surface.CURVE_TWO, Surface.CURVE_THREE
    };
    private static final Surface[] REVERSE_CURVE = {
        Surface.CURVE_REVERSE_ONE, Surface.CURVE_REVERSE_TWO, Surface.CURVE_REVERSE_THREE
    };
    private static final Surface[] RAMP = {
        Surface.RAMP_ONE, Surface.RAMP_TWO, Surface.RAMP_THREE, Surface.RAMP_FOUR
    };

    private ArchitecturalProfiles() {}

    /** Wall deflection in metres, with flat ends and continuous tangent. */
    public static double curve(double z) {
        double t = Math.clamp(z / CURVE_BLOCKS, 0, 1);
        return .94 * t * t * (3 - 2 * t);
    }

    public static double ramp(double z) {
        return Math.max(0, 1 - Math.abs(z - RAMP_BLOCKS / 2.0) / (RAMP_BLOCKS / 2.0));
    }

    static Surface curveBlock(int segment, boolean reverse) { return (reverse ? REVERSE_CURVE : CURVE)[segment]; }
    static Surface rampBlock(int segment) { return RAMP[segment]; }

    public static double[][] collisionBoxes(Surface surface) {
        int curve = java.util.List.of(CURVE).indexOf(surface);
        int reverse = java.util.List.of(REVERSE_CURVE).indexOf(surface);
        int ramp = java.util.List.of(RAMP).indexOf(surface);
        if (curve < 0 && reverse < 0 && ramp < 0) return null;
        var boxes = new double[SLICES][6];
        for (int i = 0; i < SLICES; i++) {
            double midpoint = (i + .5) / SLICES;
            double z0 = 16.0 * i / SLICES, z1 = 16.0 * (i + 1) / SLICES;
            boxes[i] = ramp < 0
                    ? new double[]{0, 0, z0, 16 * curve(curve >= 0 ? curve + midpoint : reverse + 1 - midpoint), 16, z1}
                    : new double[]{0, 0, z0, 16, 16 * ramp(ramp + midpoint), z1};
        }
        return boxes;
    }
}
