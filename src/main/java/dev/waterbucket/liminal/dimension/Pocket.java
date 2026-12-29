package dev.waterbucket.liminal.dimension;

import dev.waterbucket.liminal.generation.Architect;

/** Separate floor footprints per expedition. The gaps exceed the normal view distance. */
public record Pocket(int slot, int page) {
    public static final int SLOTS = 4;
    public static final int BASE_Y = 48;
    public static final int MAX_PAGE = 28_000;
    public static final int SPACING = 1024;

    public Pocket {
        if (slot < 0 || slot >= SLOTS || page < 0 || page > MAX_PAGE) {
            throw new IllegalArgumentException("Invalid expedition pocket");
        }
    }

    public int x() { return (slot + 1) * SPACING; }
    public int z() { return (page + 1) * SPACING; }
    public Pocket opposite() { return new Pocket(slot, page == 0 ? 1 : 0); }

    public static Pocket at(int slot, double x, double y, double z) {
        int page = (int) Math.floor(z / SPACING) - 1;
        if (page < 0 || page > MAX_PAGE) return null;
        var pocket = new Pocket(slot, page);
        return pocket.contains(x, y, z) ? pocket : null;
    }

    public boolean contains(double x, double y, double z) {
        return x >= x() && x < x() + Architect.X_SIZE
                && z >= z() && z < z() + Architect.Z_SIZE
                && y >= BASE_Y - 2 && y < BASE_Y + Architect.HEIGHT + 1;
    }
}
