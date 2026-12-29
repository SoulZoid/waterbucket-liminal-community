package dev.waterbucket.liminal.generation;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.expedition.EnvironmentRegistry;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FoundryGreyboxTest {
    private record Tile(int x, int z) {
        List<Tile> neighbors() {
            return List.of(new Tile(x - 1, z), new Tile(x + 1, z), new Tile(x, z - 1), new Tile(x, z + 1));
        }
    }

    @Test
    void plansAreRepeatableAndEveryArchetypeConnectsToTheLobby() {
        List<Blueprint.Voxel> previousFamily = null;
        for (String id : FoundryGreybox.IDS) {
            for (long seed : new long[]{-17, 0, 719, 20261212}) {
                var floor = FoundryGreybox.plan(seed, 0);
                var blueprint = FoundryGreybox.blueprint(id, floor);
                var occupied = blueprint.occupied();
                assertEquals(occupied, FoundryGreybox.blueprint(id, floor).occupied());
                assertFalse(occupied.stream().anyMatch(v -> v.x() >= 96 || v.z() >= 96));
                for (int x = 21; x <= 29; x++) {
                    assertTrue(dry(blueprint, new Tile(x, 14)), "Blocked freight threshold at x=" + x);
                }
                var reached = connected(blueprint, new Tile(16, 16));
                List<Tile> waypoints = id.equals("env_002")
                        ? List.of(new Tile(32, 14), new Tile(41, 14), new Tile(73, 29), new Tile(53, 38))
                        : List.of(new Tile(30, 14), new Tile(42, 17), new Tile(68, 46), new Tile(48, 50));
                for (Tile waypoint : waypoints) {
                    assertTrue(reached.contains(waypoint), () -> id + " seed " + seed + " unreachable: " + waypoint);
                }
                assertFalse(previousFamily != null && previousFamily.equals(occupied));
                if (id.equals("env_002")) {
                    assertTrue(occupied.stream().anyMatch(v -> v.surface() == Surface.WATER));
                    for (var water : occupied.stream().filter(v -> v.surface() == Surface.WATER).toList()) {
                        assertNotEquals(Surface.AIR, blueprint.get(water.x(), water.y() - 1, water.z()));
                        for (Tile neighbor : new Tile(water.x(), water.z()).neighbors()) {
                            assertNotEquals(Surface.AIR, blueprint.get(neighbor.x(), water.y(), neighbor.z()));
                        }
                    }
                }
                if (seed == 719 && id.equals("env_002")) previousFamily = occupied;
            }
        }
    }

    @Test
    void shippingRegistryExcludesFoundryDefinitions() {
        if (!FoundryGreybox.enabled()) {
            assertTrue(EnvironmentRegistry.builtIn().entries().stream()
                    .noneMatch(definition -> FoundryGreybox.supports(definition.id())));
        }
    }

    private static Set<Tile> connected(Blueprint blueprint, Tile start) {
        var reached = new HashSet<Tile>();
        var queue = new ArrayDeque<Tile>();
        assertTrue(dry(blueprint, start));
        reached.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            for (Tile neighbor : queue.remove().neighbors()) {
                if (dry(blueprint, neighbor) && reached.add(neighbor)) queue.add(neighbor);
            }
        }
        return reached;
    }

    private static boolean dry(Blueprint blueprint, Tile tile) {
        return tile.x() >= 0 && tile.x() < Architect.X_SIZE && tile.z() >= 0 && tile.z() < Architect.Z_SIZE
                && !blueprint.get(tile.x(), 0, tile.z()).clearLane()
                && blueprint.get(tile.x(), 1, tile.z()) == Surface.AIR
                && blueprint.get(tile.x(), 2, tile.z()) == Surface.AIR;
    }
}
