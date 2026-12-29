package dev.waterbucket.liminal.generation;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import java.util.ArrayDeque;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ArchitectTest {
    private final Architect architect = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);

    @Test
    void seedReproducesLayoutAndMaterials() {
        FloorPlan floor = architect.generate(23853, 19, null, null);
        FloorPlan identical = architect.generate(23853, 19, null, null);
        assertEquals(floor, identical);
        assertEquals(Blueprint.of(floor).occupied(), Blueprint.of(identical).occupied());
        assertNotEquals(floor.rooms(), architect.generate(23853, 20, null, null).rooms());
    }

    @Test
    void everyRoomAndDepartureArePhysicallyWalkableAcrossManySeeds() {
        for (int sample = 0; sample < 600; sample++) {
            long seed = switch (sample % 4) {
                case 0 -> Long.MIN_VALUE + sample;
                case 1 -> sample;
                case 2 -> -sample;
                default -> Long.MAX_VALUE - sample;
            };
            int depth = sample % 5 == 0 ? Integer.MAX_VALUE : sample % 37;
            FloorPlan floor = architect.generate(seed, depth, null, null);
            assertWalkable(floor);
            assertTrue(floor.passages().size() >= floor.rooms().size() + 1);
        }
    }

    @Test
    void forcedAnomalyDoesNotObstructTheFloor() {
        for (Anomaly anomaly : Anomaly.values()) {
            FloorPlan floor = architect.generate(11, 0, 1.0, anomaly);
            assertTrue(floor.rooms().stream().anyMatch(room -> room.anomaly() == anomaly));
            assertWalkable(floor);
        }
    }

    @Test
    void deepFloorsRetainContrastAndParametersAreIndependent() {
        Corruption policy = new Corruption(1, 0, 0, 0, 0, 0, 0);
        Random random = new Random(45);
        int pristine = 0;
        int altered = 0;
        for (int i = 0; i < 500; i++) {
            var result = policy.sample(100, null, random);
            if (result.pristine()) pristine++;
            if (result.materialShift()) altered++;
            assertFalse(result.stretched() || result.lightFailure() || result.fractured()
                    || result.skewed() || result.displacedFurniture() || result.anomalous());
            assertFalse(policy.sample(0, null, random).materialShift());
        }
        assertTrue(pristine > 30 && pristine < 100);
        assertTrue(altered > 390);
    }

    @Test
    void depthChangesStructureAndFixtureFamiliesAfterCorruptionSaturates() {
        var early = architect.generate(719, 1, null, null);
        var service = architect.generate(719, 50, null, null);
        var inverted = architect.generate(719, 100, null, null);
        assertTrue(early.rooms().stream().allMatch(room -> room.stage() == VisualStage.OCCUPIED));
        assertTrue(service.rooms().stream().anyMatch(room -> room.stage() == VisualStage.SERVICE));
        assertTrue(inverted.rooms().stream().anyMatch(room -> room.stage() == VisualStage.INVERTED));
        assertTrue(inverted.rooms().stream().mapToInt(FloorPlan.Room::height).sum()
                > service.rooms().stream().mapToInt(FloorPlan.Room::height).sum());
        assertTrue(Blueprint.of(service).occupied().stream().anyMatch(voxel -> voxel.surface() == Surface.PIPE));
        assertTrue(Blueprint.of(inverted).occupied().stream().anyMatch(voxel -> voxel.surface() == Surface.GLASS_HIGHLIGHT));
        assertTrue(Blueprint.of(early).occupied().stream().anyMatch(voxel -> voxel.surface() == Surface.DESK_TERMINAL));
        assertTrue(architect.generate(719, 100, 0.0, null).rooms().stream()
                .allMatch(room -> room.stage() == VisualStage.OCCUPIED));
    }

    private static void assertWalkable(FloorPlan floor) {
        Blueprint blueprint = Blueprint.of(floor);
        var entry = floor.rooms().get(floor.entry());
        boolean[][] visited = new boolean[Architect.X_SIZE][Architect.Z_SIZE];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{entry.x(), entry.z()});
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] pos = queue.removeFirst();
            int x = pos[0];
            int z = pos[1];
            if (x < 0 || z < 0 || x >= Architect.X_SIZE || z >= Architect.Z_SIZE || visited[x][z]) continue;
            if (blueprint.get(x, 0, z) == Surface.AIR || !blueprint.get(x, 1, z).clearLane()
                    || !blueprint.get(x, 2, z).clearLane()) continue;
            visited[x][z] = true;
            for (int[] direction : directions) queue.add(new int[]{x + direction[0], z + direction[1]});
        }
        for (var room : floor.rooms()) {
            assertTrue(visited[room.x()][room.z()], "Seed " + floor.seed() + ", unreachable room " + room.id());
        }
        var exit = floor.rooms().get(floor.exit());
        assertEquals(Surface.DEPARTURE, blueprint.get(exit.x(), 0, exit.z()));
    }
}
