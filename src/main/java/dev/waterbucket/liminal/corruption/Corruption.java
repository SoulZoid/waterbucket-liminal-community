package dev.waterbucket.liminal.corruption;

import java.util.Objects;
import java.util.random.RandomGenerator;

/** Independent probabilities for each architectural change. */
public record Corruption(double materials, double proportions, double furniture,
                         double structure, double lighting, double anomaly, double spatial) {
    public static final Corruption DEFAULT = new Corruption(.85, .85, .65, .8, .8, .9, .7);
    public static final Corruption NONE = new Corruption(0, 0, 0, 0, 0, 0, 0);

    public Corruption {
        for (double value : new double[]{materials, proportions, furniture, structure, lighting, anomaly, spatial}) {
            if (!Double.isFinite(value) || value < 0 || value > 1) {
                throw new IllegalArgumentException("Corruption probabilities must be between 0 and 1");
            }
        }
    }

    public static double intensity(int depth) {
        if (depth < 0) {
            throw new IllegalArgumentException("Depth must be nonnegative");
        }
        return 1 - Math.exp(-depth / 13.0);
    }

    public RoomEffects sample(int depth, Double forcedIntensity, RandomGenerator random) {
        Objects.requireNonNull(random, "random");
        double natural = intensity(depth);
        double level = forcedIntensity == null ? natural : forcedIntensity;
        if (!Double.isFinite(level) || level < 0 || level > 1) {
            throw new IllegalArgumentException("Forced corruption must be between 0 and 1");
        }
        boolean pristine = level > .35 && random.nextDouble() < .12;
        double effective = pristine ? 0 : level;
        return new RoomEffects(pristine, chance(random, materials, effective),
                chance(random, proportions, effective), chance(random, furniture, effective),
                chance(random, structure, effective), chance(random, lighting, effective),
                chance(random, anomaly, effective), chance(random, spatial, effective));
    }

    private static boolean chance(RandomGenerator random, double weight, double level) {
        return random.nextDouble() < weight * level;
    }

    public record RoomEffects(boolean pristine, boolean materialShift, boolean stretched,
                              boolean displacedFurniture, boolean fractured,
                              boolean lightFailure, boolean anomalous, boolean skewed) {}
}
