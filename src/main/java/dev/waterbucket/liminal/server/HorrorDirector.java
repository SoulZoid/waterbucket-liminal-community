package dev.waterbucket.liminal.server;

import java.util.Random;

/** Expedition pacing, sampled once per second on the server. */
final class HorrorDirector {
    enum Tension { CALM, UNEASE, SUSPICION, ESCALATION, DANGER, RECOVERY }
    record Conditions(double darkness, double separation, double noise, double progress, boolean danger) {}

    private final Random random;
    private Tension tension = Tension.CALM;
    private double intensity;
    private int quietSeconds;
    private int recoverySeconds;
    private int threatCooldown = 50;

    HorrorDirector(long seed) {
        random = new Random(seed);
    }

    Tension tension() {
        return tension;
    }

    boolean threatOpportunity(int averageSeconds) {
        return averageSeconds > 0 && threatCooldown == 0
                && (tension == Tension.UNEASE || tension == Tension.SUSPICION || tension == Tension.ESCALATION)
                && random.nextInt(averageSeconds) == 0;
    }

    void threatStarted() {
        threatCooldown = 110;
    }

    boolean update(Conditions conditions) {
        if (threatCooldown > 0) threatCooldown--;
        double pressure = .34 * conditions.darkness() + .30 * conditions.separation()
                + .22 * conditions.noise() + .14 * conditions.progress();
        intensity += (Math.clamp(pressure, 0, 1) - intensity) * .12;
        if (conditions.danger()) {
            recoverySeconds = 25;
            quietSeconds = 0;
            tension = Tension.DANGER;
            return false;
        }
        if (recoverySeconds > 0) {
            recoverySeconds--;
            tension = Tension.RECOVERY;
            return false;
        }
        quietSeconds++;
        double suspense = intensity + Math.min(.18, quietSeconds / 500.0);
        tension = suspense >= .58 ? Tension.ESCALATION : suspense >= .36 ? Tension.SUSPICION
                : suspense >= .17 ? Tension.UNEASE : Tension.CALM;
        if (quietSeconds < 24 || random.nextDouble() >= .006 + suspense * suspense * .10) return false;
        quietSeconds = 0;
        return true;
    }
}
