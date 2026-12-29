package dev.waterbucket.liminal.generation;

/** Depth keeps changing the design language after the individual effect probabilities saturate. */
public enum VisualStage {
    OCCUPIED,
    NEGLECTED,
    SERVICE,
    INVERTED;

    static VisualStage choose(int depth, Double override, boolean pristine, int variation) {
        if (pristine) return OCCUPIED;
        long effectiveDepth = override == null ? depth : Math.round(90 * override);
        effectiveDepth += variation;
        if (effectiveDepth < 10) return OCCUPIED;
        if (effectiveDepth < 30) return NEGLECTED;
        if (effectiveDepth < 72) return SERVICE;
        return INVERTED;
    }
}
