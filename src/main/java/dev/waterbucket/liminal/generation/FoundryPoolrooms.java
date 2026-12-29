package dev.waterbucket.liminal.generation;

import java.util.SplittableRandom;

/** Placeholder tilework, flooded lanes and sightlines for ENV-002. */
final class FoundryPoolrooms {
    private FoundryPoolrooms() {}

    static void paint(Blueprint blueprint, long seed) {
        var random = new SplittableRandom(seed);
        tiledShell(blueprint, 25, 10, 36, 18, 4);
        tiledShell(blueprint, 37, 6, 70, 35, 10);
        tiledShell(blueprint, 71, 8, 88, 34, 5);
        tiledShell(blueprint, 42, 36, 65, 53, 6);

        // The vestibule compresses the approach before the tall basin hall.
        opening(blueprint, 25, 12, 25, 16, 3);
        opening(blueprint, 36, 12, 37, 16, 3);
        opening(blueprint, 70, 11, 71, 15, 3);
        opening(blueprint, 70, 27, 71, 31, 3);
        opening(blueprint, 47, 35, 51, 36, 3);
        opening(blueprint, 57, 35, 61, 36, 3);
        blueprint.set(29, 4, 14, Surface.LIGHT);

        // Tile reveals form the portals, with the light tucked into the rooms beyond.
        galleryPortal(blueprint, 11, 15);
        galleryPortal(blueprint, 27, 31);
        bayPortal(blueprint, 47, 51);
        bayPortal(blueprint, 57, 61);

        // Broad dry promenades surround an asymmetric basin with raised crossing tiles.
        basin(blueprint, 44, 12, 62, 28);
        // The three-wide stair aprons climb to the intact coping without lowering the water barrier.
        blueprint.fill(43, 1, 15, 43, 1, 17, Surface.TREAD_TWO);
        blueprint.fill(63, 1, 15, 63, 1, 17, Surface.TREAD_TWO);
        for (int x = 48; x <= 58; x += 5) {
            blueprint.fill(x, 1, 19, x + 2, 1, 21, Surface.CERAMIC_FLOOR);
        }
        for (int x : new int[]{43, 53, 63}) {
            vaultRib(blueprint, x);
            blueprint.set(x, 8, 12, Surface.FLUORESCENT_COLD);
            blueprint.set(x, 8, 29, Surface.FLUORESCENT_COLD);
        }
        // Sparse coping lights draw out the surface while leaving dark gaps between basins.
        for (int x : new int[]{47, 54, 60}) {
            blueprint.set(x, 1, 12, Surface.LIGHT_DIM);
            blueprint.set(x, 1, 28, Surface.LIGHT_DIM);
        }
        blueprint.set(44, 1, 19, Surface.LIGHT_DIM);
        blueprint.set(62, 1, 19, Surface.LIGHT_DIM);
        for (int x : new int[]{41, 53, 65}) {
            blueprint.set(x, 3, 6, Surface.LIGHT);
            if (x != 65) blueprint.set(x, 3, 35, Surface.LIGHT);
        }

        // Two open throats join the low lap gallery to the hall as a loop.
        basin(blueprint, 77, 11, 84, 31);
        blueprint.fill(77, 1, 21, 84, 1, 21, Surface.CERAMIC_FLOOR);
        for (int z : new int[]{14, 25}) {
            blueprint.set(77, 1, z, Surface.LIGHT_DIM);
            blueprint.set(84, 1, z, Surface.LIGHT_DIM);
        }
        for (int z = 12; z <= 30; z += 6) {
            blueprint.set(74, 5, z, Surface.FLUORESCENT_COLD);
            blueprint.set(86, 5, z, Surface.FLUORESCENT_COLD);
        }

        // The south loop is a quiet, enclosed rest bay with a smaller wading pool.
        basin(blueprint, 50, 42, 57, 49);
        blueprint.fill(45, 1, 41, 45, 1, 49, Surface.CERAMIC_FLOOR);
        blueprint.fill(62, 1, 43, 62, 1, 49, Surface.CERAMIC_FLOOR);
        blueprint.set(47, 6, 42, Surface.LIGHT);
        blueprint.set(61, 6, 46, Surface.LIGHT);
        blueprint.set(50, 1, 44, Surface.LIGHT_DIM);
        blueprint.set(57, 1, 47, Surface.LIGHT_DIM);
        blueprint.set(53, 3, 53, Surface.LIGHT);

        // Seed variation changes tile and lighting details while preserving routes.
        int recess = random.nextBoolean() ? 46 : 60;
        blueprint.set(recess, 3, 53, Surface.LIGHT_DIM);
        int inset = random.nextInt(14, 27);
        blueprint.fill(88, 2, inset, 88, 2, inset + 3, Surface.DAMP_WALL);
    }

    private static void galleryPortal(Blueprint blueprint, int north, int south) {
        blueprint.fill(69, 1, north - 1, 71, 4, north - 1, Surface.DAMP_WALL);
        blueprint.fill(69, 1, south + 1, 71, 4, south + 1, Surface.DAMP_WALL);
        blueprint.fill(69, 4, north, 71, 4, south, Surface.CERAMIC_WALL);
        blueprint.set(72, 4, (north + south) / 2, Surface.FLUORESCENT_COLD);
    }

    private static void bayPortal(Blueprint blueprint, int west, int east) {
        blueprint.fill(west - 1, 1, 34, west - 1, 4, 36, Surface.DAMP_WALL);
        blueprint.fill(east + 1, 1, 34, east + 1, 4, 36, Surface.DAMP_WALL);
        blueprint.fill(west, 4, 34, east, 4, 36, Surface.CERAMIC_WALL);
        blueprint.fill(west, 5, 36, east, 5, 37, Surface.CERAMIC_WALL);
        blueprint.set((west + east) / 2, 4, 37, Surface.FLUORESCENT_COLD);
    }

    private static void tiledShell(Blueprint blueprint, int west, int north, int east, int south, int height) {
        blueprint.fill(west, 0, north, east, 0, south, Surface.CERAMIC_FLOOR);
        blueprint.fill(west, height, north, east, height, south, Surface.CERAMIC_WALL);
        for (int x : new int[]{west, east}) {
            blueprint.fill(x, 1, north, x, height - 1, south, Surface.CERAMIC_WALL);
            blueprint.fill(x, 2, north, x, 2, south, Surface.DAMP_WALL);
        }
        for (int z : new int[]{north, south}) {
            blueprint.fill(west, 1, z, east, height - 1, z, Surface.CERAMIC_WALL);
            blueprint.fill(west, 2, z, east, 2, z, Surface.DAMP_WALL);
        }
    }

    private static void opening(Blueprint blueprint, int x0, int z0, int x1, int z1, int height) {
        blueprint.fill(x0, 1, z0, x1, height, z1, Surface.AIR);
    }

    private static void basin(Blueprint blueprint, int west, int north, int east, int south) {
        blueprint.fill(west, 1, north, east, 1, south, Surface.CERAMIC_FLOOR);
        blueprint.fill(west + 1, 1, north + 1, east - 1, 1, south - 1, Surface.WATER);
    }

    private static void vaultRib(Blueprint blueprint, int x) {
        blueprint.fill(x, 6, 7, x, 9, 7, Surface.CERAMIC_WALL);
        blueprint.fill(x, 8, 8, x, 9, 9, Surface.CERAMIC_WALL);
        blueprint.fill(x, 9, 10, x, 9, 31, Surface.CERAMIC_WALL);
        blueprint.fill(x, 8, 32, x, 9, 33, Surface.CERAMIC_WALL);
        blueprint.fill(x, 6, 34, x, 9, 34, Surface.CERAMIC_WALL);
    }
}
