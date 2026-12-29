package dev.waterbucket.liminal.survival;

public record SurvivalRules(boolean lethalDarkness) {
    public static final SurvivalRules DEFAULT = new SurvivalRules(false);
}
