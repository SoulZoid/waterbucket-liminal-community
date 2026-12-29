package dev.waterbucket.liminal.interaction;

/** Server-side press/release gate. Cooldowns are measured in game ticks. */
public final class PrimaryInput {
    private static final int COOLDOWN_TICKS = 4;
    private boolean held;
    private long nextPress;

    public boolean press(long tick) {
        if (held) return false;
        held = true;
        if (tick < nextPress) return false;
        nextPress = tick + COOLDOWN_TICKS;
        return true;
    }

    public boolean held() {
        return held;
    }

    public void release() {
        held = false;
    }
}
