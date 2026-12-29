package dev.waterbucket.liminal.survival;

/** Server tick timeline. Negative anchors denote the nearby ground. No ownership change before RELEASE. */
public record EquipmentAction(int source, int destination, long started, int duration) {
    public enum Phase { REACH, RUMMAGE, GRASP, RETRIEVE, TRANSFER, ATTACH, RELEASE }

    public EquipmentAction {
        if (duration < 1) throw new IllegalArgumentException("Duration must be positive");
    }

    public float progress(double tick) {
        return (float) Math.clamp((tick - started) / duration, 0, 1);
    }

    public Phase phase(long tick) {
        float progress = progress(tick);
        if (progress < .2f) return Phase.REACH;
        if (source >= PhysicalKit.CARGO && progress < .35f) return Phase.RUMMAGE;
        if (progress < .4f) return Phase.GRASP;
        if (progress < .55f) return Phase.RETRIEVE;
        if (progress < .8f) return Phase.TRANSFER;
        return progress < 1 ? Phase.ATTACH : Phase.RELEASE;
    }

    public boolean interrupted(boolean allowed, boolean sameLocation, long expected, long current) {
        return !allowed || !sameLocation || expected != current;
    }
}
