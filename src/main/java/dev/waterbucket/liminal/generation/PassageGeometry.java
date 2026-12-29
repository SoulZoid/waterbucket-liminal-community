package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.generation.FloorPlan.Passage;
import java.util.List;

/** Floor-local walkable footprint used by the block painter and native renderer. */
public final class PassageGeometry {
    private PassageGeometry() {}

    public static boolean[][] footprint(List<NativeRoom> rooms, List<FloorPlan.Passage> passages) {
        boolean[][] paths = new boolean[Architect.X_SIZE][Architect.Z_SIZE];
        for (Passage passage : passages) {
            NativeRoom a = rooms.get(passage.a());
            NativeRoom b = rooms.get(passage.b());
            int half = passage.width() / 2;
            int bend = passage.bend();
            if (passage.b() - passage.a() == 1) {
                mark(paths, a.eastWall(), a.centerZ() - half, bend, a.centerZ() + half);
                mark(paths, bend - half, Math.min(a.centerZ(), b.centerZ()), bend + half, Math.max(a.centerZ(), b.centerZ()));
                mark(paths, bend, b.centerZ() - half, b.westWall(), b.centerZ() + half);
            } else {
                mark(paths, a.centerX() - half, a.southWall(), a.centerX() + half, bend);
                mark(paths, Math.min(a.centerX(), b.centerX()), bend - half, Math.max(a.centerX(), b.centerX()), bend + half);
                mark(paths, b.centerX() - half, bend, b.centerX() + half, b.northWall());
            }
        }
        return paths;
    }

    private static void mark(boolean[][] paths, int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) paths[x][z] = true;
        }
    }
}
