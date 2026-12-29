package dev.waterbucket.liminal.anomaly;

import dev.waterbucket.liminal.generation.Theme;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Weights are relative within the entries compatible with the current floor. */
public record AnomalyPolicy(Map<Anomaly, Rule> rules) {
    private static final Set<Theme> BOTH = Set.of(Theme.OFFICE, Theme.HOTEL);
    public static final AnomalyPolicy DEFAULT = new AnomalyPolicy(Map.of(
            Anomaly.STREETLIGHT, new Rule(32, 1, BOTH),
            Anomaly.FALSE_DOOR, new Rule(45, 0, BOTH),
            Anomaly.INDOOR_TREE, new Rule(14, 4, BOTH),
            Anomaly.OVERSIZED_DESK, new Rule(20, 3, Set.of(Theme.OFFICE)),
            Anomaly.STRANDED_STAIR, new Rule(9, 7, BOTH),
            Anomaly.PRISTINE_KIOSK, new Rule(1, 12, Set.of(Theme.HOTEL))));

    public AnomalyPolicy {
        rules = Map.copyOf(rules);
        if (rules.containsKey(Anomaly.NONE)) {
            throw new IllegalArgumentException("NONE cannot have a placement rule");
        }
    }

    public Anomaly select(Theme theme, int depth, boolean enabled, RandomGenerator random) {
        if (!enabled) return Anomaly.NONE;
        int total = rules.values().stream().filter(rule -> rule.supports(theme, depth)).mapToInt(Rule::weight).sum();
        if (total == 0) return Anomaly.NONE;
        int roll = random.nextInt(total);
        // Enumeration order keeps seeded selection independent of JSON map order.
        for (Anomaly anomaly : Anomaly.values()) {
            Rule rule = rules.get(anomaly);
            if (rule != null && rule.supports(theme, depth)) {
                roll -= rule.weight();
                if (roll < 0) return anomaly;
            }
        }
        throw new IllegalStateException("No eligible anomaly selected");
    }

    public record Rule(int weight, int minimumDepth, Set<Theme> themes) {
        public Rule {
            themes = Set.copyOf(themes);
            if (weight < 0 || weight > 10_000 || minimumDepth < 0) {
                throw new IllegalArgumentException("Invalid anomaly weight or depth");
            }
        }

        private boolean supports(Theme theme, int depth) {
            return weight > 0 && depth >= minimumDepth && themes.contains(theme);
        }
    }
}
