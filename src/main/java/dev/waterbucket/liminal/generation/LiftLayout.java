package dev.waterbucket.liminal.generation;

/** Commercial lift coordinates. Both cabins share the same local boarding footprint. */
public record LiftLayout(int x, int z) {
    public static boolean installed(FloorPlan floor) {
        return floor.architecture() != null && floor.architecture().refinedVisuals();
    }

    public static LiftLayout at(FloorPlan floor, int room) {
        var space = floor.rooms().get(room);
        return new LiftLayout(space.x() - 1, space.south() - 4);
    }

    public static int landing(FloorPlan floor) {
        return installed(floor) && floor.depth() > 0 ? floor.entry() : floor.exit();
    }

    OfficeObjective.Point call() { return new OfficeObjective.Point(x - 2, 2, z - 1); }

    OfficeObjective.Point panel() { return new OfficeObjective.Point(x + 2, 2, z + 1); }

    public boolean contains(double px, double py, double pz) {
        return px >= x - .8 && px < x + 2.8 && pz >= z + .82 && pz < z + 3.9
                && py >= 1 && py < 3;
    }

    void build(Blueprint shell, FloorPlan.Room lobby) {
        int ceiling = lobby.height();
        // The public wall conceals the full shaft and door pockets across the lobby.
        shell.fill(lobby.left() + 1, 1, z, x - 2, ceiling - 1, z, Surface.OFFICE_PAINT);
        shell.fill(x + 3, 1, z, lobby.right() - 1, ceiling - 1, z, Surface.OFFICE_PAINT);
        for (int trim = lobby.left() + 2; trim <= x - 2; trim++) {
            shell.set(trim, 1, z - 1, Surface.BASEBOARD, Facing.SOUTH);
        }
        for (int trim = x + 3; trim <= lobby.right() - 2; trim++) {
            shell.set(trim, 1, z - 1, Surface.BASEBOARD, Facing.SOUTH);
        }
        shell.fill(x - 2, 0, z, x + 3, 0, z + 4, Surface.RUBBER);
        shell.fill(x - 2, 1, z + 1, x - 2, 3, z + 4, Surface.INDUSTRIAL_STEEL);
        shell.fill(x + 3, 1, z + 1, x + 3, 3, z + 4, Surface.INDUSTRIAL_STEEL);
        shell.fill(x - 2, 1, z + 4, x + 3, 3, z + 4, Surface.INDUSTRIAL_STEEL);
        shell.fill(x - 1, 1, z, x + 2, 3, z + 3, Surface.AIR);
        shell.fill(x - 1, 4, z + 1, x + 2, 4, z + 3, Surface.INDUSTRIAL_STEEL);
        shell.fill(x - 1, 4, z, x + 2, ceiling, z, Surface.OFFICE_PAINT);
        shell.set(x, 3, z + 2, Surface.OFFICE_FIXTURE);
    }
}
