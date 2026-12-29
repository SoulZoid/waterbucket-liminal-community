package dev.waterbucket.liminal.survival;

/** Server-side time spent in low block light. One update per second. */
public record Exposure(int seconds) {
    public static final Exposure CLEAR = new Exposure(0);

    public Exposure {
        seconds = Math.max(0, Math.min(45, seconds));
    }

    public Exposure update(int blockLight) {
        return new Exposure(blockLight < 2 ? Math.min(45, seconds + 1) : Math.max(0, seconds - 3));
    }

    public boolean warning() { return seconds >= 20; }
    public boolean damaging() { return seconds >= 35; }
}
