package dev.waterbucket.liminal.generation;

import java.util.SplittableRandom;

/** ENV-003, a concrete drive aisle with a loading court and a pedestrian service loop. */
final class FoundryParking {
    private FoundryParking() {}

    static void paint(Blueprint blueprint, long seed) {
        var random = new SplittableRandom(seed);
        shell(blueprint, 25, 10, 38, 18, 4);
        shell(blueprint, 38, 6, 83, 43, 5);
        shell(blueprint, 58, 43, 88, 65, 7);
        shell(blueprint, 35, 43, 58, 59, 4);

        blueprint.fill(25, 1, 12, 25, 3, 16, Surface.AIR);
        blueprint.fill(38, 1, 12, 38, 3, 16, Surface.AIR);
        blueprint.fill(65, 1, 43, 72, 4, 43, Surface.AIR);
        blueprint.fill(78, 1, 43, 80, 3, 43, Surface.AIR);
        blueprint.fill(47, 1, 43, 49, 3, 43, Surface.AIR);
        blueprint.fill(58, 1, 53, 58, 3, 55, Surface.AIR);

        approach(blueprint);
        parkingDeck(blueprint, random);
        loadingCourt(blueprint);
        serviceWalk(blueprint);
        loadingFork(blueprint);
    }

    private static void shell(Blueprint blueprint, int west, int north, int east, int south, int height) {
        blueprint.fill(west, 0, north, east, 0, south, Surface.POLISHED_CONCRETE);
        blueprint.fill(west, height, north, east, height, south, Surface.CONCRETE_CEILING);
        blueprint.fill(west, 1, north, west, height - 1, south, Surface.CONCRETE);
        blueprint.fill(east, 1, north, east, height - 1, south, Surface.CONCRETE);
        blueprint.fill(west, 1, north, east, height - 1, north, Surface.CONCRETE);
        blueprint.fill(west, 1, south, east, height - 1, south, Surface.CONCRETE);
    }

    private static void approach(Blueprint blueprint) {
        blueprint.fill(25, 0, 14, 38, 0, 14, Surface.PAINTED_CONCRETE);
        blueprint.set(29, 3, 14, Surface.INDUSTRIAL_FIXTURE, Facing.EAST);
        blueprint.set(35, 3, 14, Surface.INDUSTRIAL_FIXTURE, Facing.EAST);
        // The projecting beam makes the approach feel low before the deck opens up.
        blueprint.fill(32, 3, 11, 32, 3, 17, Surface.CONCRETE);
    }

    private static void parkingDeck(Blueprint blueprint, SplittableRandom random) {
        for (int x = 41; x <= 79; x += 5) {
            blueprint.fill(x, 0, 8, x, 0, 15, Surface.PAINTED_CONCRETE);
            blueprint.fill(x, 0, 32, x, 0, 39, Surface.PAINTED_CONCRETE);
        }
        blueprint.fill(40, 0, 16, 81, 0, 16, Surface.PAINTED_CONCRETE);
        blueprint.fill(40, 0, 31, 81, 0, 31, Surface.PAINTED_CONCRETE);
        // Offset islands preserve two drive lanes and yield different sightlines in each.
        for (int x : new int[]{46, 56, 67, 77}) {
            int z = x < 60 ? 22 : 25;
            blueprint.fill(x - 1, 0, z - 2, x + 2, 0, z + 2, Surface.RUBBER);
            blueprint.fill(x, 1, z, x + 1, 4, z + 1, Surface.COLUMN);
            blueprint.fill(x, 1, z, x + 1, 1, z + 1, Surface.PAINTED_CONCRETE);
            blueprint.fill(x, 4, 7, x + 1, 4, 42, Surface.CONCRETE);
            blueprint.set(x, 3, 13, Surface.INDUSTRIAL_FIXTURE);
            blueprint.set(x, 3, 34, random.nextBoolean() ? Surface.INDUSTRIAL_FIXTURE : Surface.EMERGENCY_LIGHT);
        }
        // Long seams pick out the loading lane and pedestrian detour independently.
        blueprint.fill(68, 0, 32, 68, 0, 43, Surface.RUBBER);
        blueprint.fill(48, 0, 40, 48, 0, 43, Surface.METAL_GRID);
        blueprint.set(48, 3, 42, Surface.EMERGENCY_LIGHT);
    }

    private static void loadingCourt(Blueprint blueprint) {
        blueprint.fill(65, 0, 44, 72, 0, 61, Surface.CONCRETE);
        blueprint.fill(60, 1, 62, 86, 1, 64, Surface.CONCRETE);
        for (int x : new int[]{64, 74, 84}) {
            blueprint.fill(x - 3, 2, 65, x + 3, 5, 65, Surface.INDUSTRIAL_STEEL);
            blueprint.set(x, 5, 62, Surface.INDUSTRIAL_FIXTURE);
        }
        blueprint.set(68, 5, 49, Surface.EMERGENCY_LIGHT);
        blueprint.fill(72, 0, 54, 85, 0, 54, Surface.METAL_GRID);
    }

    private static void loadingFork(Blueprint blueprint) {
        // The deep transfer beam and projecting dispatch booth distinguish the truck entrance
        // from the unobtrusive side opening. Drivers can still see the court beneath the beam.
        blueprint.fill(64, 4, 41, 73, 5, 44, Surface.INDUSTRIAL_STEEL);
        blueprint.fill(63, 1, 42, 64, 4, 44, Surface.CONCRETE);
        blueprint.fill(73, 1, 42, 74, 4, 44, Surface.CONCRETE);
        blueprint.set(66, 3, 42, Surface.INDUSTRIAL_FIXTURE, Facing.EAST);
        blueprint.set(71, 3, 44, Surface.INDUSTRIAL_FIXTURE, Facing.EAST);

        blueprint.fill(74, 0, 44, 77, 0, 49, Surface.RUBBER);
        blueprint.fill(74, 1, 44, 77, 1, 49, Surface.PAINTED_CONCRETE);
        for (int z = 45; z < 49; z++) {
            blueprint.set(74, 2, z, Surface.GLASS_PARTITION, Facing.WEST);
            blueprint.set(74, 3, z, Surface.GLASS_PARTITION, Facing.WEST);
        }
        for (int x = 74; x < 77; x++) {
            blueprint.set(x, 2, 49, Surface.GLASS_PARTITION, Facing.SOUTH);
            blueprint.set(x, 3, 49, Surface.GLASS_PARTITION, Facing.SOUTH);
        }
        blueprint.fill(77, 2, 44, 77, 3, 49, Surface.INDUSTRIAL_STEEL);
        blueprint.fill(74, 4, 44, 77, 4, 49, Surface.INDUSTRIAL_STEEL);
        blueprint.set(75, 3, 47, Surface.LIGHT_DIM);

        // A shallower frame and a recessed lamp identify the pedestrian opening at walking scale.
        blueprint.fill(58, 4, 52, 61, 4, 56, Surface.INDUSTRIAL_STEEL);
        blueprint.fill(59, 1, 52, 60, 3, 52, Surface.CONCRETE);
        blueprint.fill(59, 1, 56, 60, 3, 56, Surface.CONCRETE);
        blueprint.set(60, 3, 54, Surface.INDUSTRIAL_FIXTURE, Facing.EAST);
    }

    private static void serviceWalk(Blueprint blueprint) {
        blueprint.fill(36, 1, 50, 45, 3, 50, Surface.CONCRETE);
        blueprint.fill(51, 1, 48, 51, 3, 52, Surface.CONCRETE);
        blueprint.fill(48, 0, 44, 48, 0, 54, Surface.METAL_GRID);
        blueprint.fill(48, 0, 54, 57, 0, 54, Surface.METAL_GRID);
        blueprint.set(48, 3, 46, Surface.EMERGENCY_LIGHT);
        blueprint.set(54, 3, 54, Surface.INDUSTRIAL_FIXTURE, Facing.EAST);
        for (int x = 36; x <= 40; x++) {
            blueprint.set(x, 2, 56, Surface.PIPE, Facing.EAST);
        }
    }
}
