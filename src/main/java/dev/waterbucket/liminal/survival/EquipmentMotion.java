package dev.waterbucket.liminal.survival;

/** Time-based transitions for the client rig. Values are normalized and unitless. */
public final class EquipmentMotion {
    public static final long HOLSTER = 115_000_000L;
    public static final long DRAW = 225_000_000L;

    private EquipmentMotion() {}

    public static float ease(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    public static float hidden(long elapsed, boolean holstering) {
        float fraction = (float) elapsed / (holstering ? HOLSTER : DRAW);
        return holstering ? ease(fraction) : 1 - ease(fraction);
    }

    public static float settle(float current, float target, long elapsed) {
        if (elapsed <= 0) return current;
        return target + (current - target) * (float) Math.exp(-elapsed / 83_000_000.0);
    }

    public static float touch(long elapsed) {
        float fraction = Math.clamp(elapsed / 260_000_000f, 0, 1);
        return ease(fraction < .38f ? fraction / .38f : (1 - fraction) / .62f);
    }
}
