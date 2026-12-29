package dev.waterbucket.liminal.audio;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.NativeRoom;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AcousticGraphTest {
    private static final Pocket POCKET = new Pocket(0, 0);
    private static final Architect ARCHITECT = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);

    private static Vec3 center(FloorPlan.Room room) {
        return new Vec3(POCKET.x() + room.x() + .5, Pocket.BASE_Y + 1.4, POCKET.z() + room.z() + .5);
    }

    @Test
    void concreteLeaksLessHighFrequencyEnergyThanWoodGlassOrFurniture() {
        var floor = ARCHITECT.office(719, 0, null, null);
        var graph = new AcousticGraph(POCKET, floor);
        var listener = center(floor.rooms().getFirst());
        var source = listener.add(3, 0, 0);
        var wall = graph.hear(listener, source, AcousticMaterial.MASONRY, 1);
        var glass = graph.hear(listener, source, AcousticMaterial.GLASS, 1);
        var wood = graph.hear(listener, source, AcousticMaterial.WOOD, 1);
        assertTrue(wall.gain() < wood.gain() && wood.gain() < glass.gain());
        assertTrue(wall.brightness() < wood.brightness() && wood.brightness() < glass.brightness());
    }

    @Test
    void generatedCorridorsCarrySoundAroundWallsAndDirectTheSoundToTheDoor() {
        var floor = ARCHITECT.office(719, 0, null, null);
        var graph = new AcousticGraph(POCKET, floor);
        var ear = center(floor.rooms().get(0));
        var source = center(floor.rooms().get(5));
        var route = graph.hear(ear, source, AcousticMaterial.MASONRY, 1);
        assertTrue(route.routed());
        assertTrue(route.length() > ear.distanceTo(source));
        assertTrue(route.arrival().distanceTo(source) > 4);
    }

    @Test
    void closingAndReopeningPortalInvalidatesCachedRoutes() {
        var floor = ARCHITECT.office(719, 0, null, null);
        var only = new FloorPlan(floor.seed(), 0, floor.theme(), floor.rooms(),
                List.of(floor.passages().getFirst()), floor.entry(), floor.exit(), floor.objective());
        var graph = new AcousticGraph(POCKET, only);
        var ear = center(only.rooms().get(0));
        var source = center(only.rooms().get(1));
        var portal = graph.probes().getFirst();
        float open = graph.hear(ear, source, AcousticMaterial.MASONRY, 1).gain();
        graph.refresh(1, pos -> pos.equals(portal) ? AcousticMaterial.METAL : AcousticMaterial.OPEN);
        float closed = graph.hear(ear, source, AcousticMaterial.MASONRY, 1).gain();
        assertTrue(closed < open * .6);
        graph.refresh(2, pos -> AcousticMaterial.OPEN);
        assertEquals(open, graph.hear(ear, source, AcousticMaterial.MASONRY, 1).gain());
        assertEquals(2, graph.revision());
    }

    @Test
    void disconnectedRoomsHaveNoIndirectRouteAndHeightAffectsDistance() {
        var floor = ARCHITECT.office(719, 0, null, null);
        var disconnected = new FloorPlan(floor.seed(), 0, floor.theme(), floor.rooms(), List.of(),
                floor.entry(), floor.exit(), floor.objective());
        var graph = new AcousticGraph(POCKET, disconnected);
        var ear = center(floor.rooms().get(0));
        var otherRoom = center(floor.rooms().get(1));
        assertEquals(0, graph.hear(ear, otherRoom, AcousticMaterial.UNLOADED, 1).gain());
        var above = ear.add(0, 6, 0);
        assertEquals(above, graph.hear(ear, above, AcousticMaterial.OPEN, 1).arrival());
        assertTrue(graph.hear(ear, above, AcousticMaterial.OPEN, 1).gain()
                < graph.hear(ear, ear.add(0, 1, 0), AcousticMaterial.OPEN, 1).gain());
    }

    @Test
    void profilesVaryWithFamilyAndRoomDimensions() {
        var floor = ARCHITECT.generate(719, 35, null, null);
        var pool = floor.rooms().stream().filter(room -> NativeRoom.from(floor, room).family() == NativeRoom.Family.POOL)
                .findFirst().orElseThrow();
        var office = floor.rooms().get(floor.entry());
        assertTrue(RoomAcoustics.forRoom(floor, pool).decaySeconds() > RoomAcoustics.forRoom(floor, office).decaySeconds());
        var unique = floor.rooms().stream().map(room -> RoomAcoustics.forRoom(floor, room).decaySeconds()).distinct().count();
        assertTrue(unique > 3);
    }

    @Test
    void historyIsExpiringBoundedAndExpeditionScoped() {
        UUID run = UUID.randomUUID();
        var history = new NoiseHistory(run);
        var profile = new RoomAcoustics("OFFICE", .3f, .1f, 30);
        assertThrows(IllegalArgumentException.class, () -> history.add(new NoiseHistory.Event(UUID.randomUUID(),
                null, Vec3.ZERO, NoiseHistory.Category.WATER, 1, 0, 10, profile)));
        for (int n = 0; n < 2_000; n++) history.add(new NoiseHistory.Event(run, null, Vec3.ZERO,
                NoiseHistory.Category.WATER, 1, n, 24, profile));
        assertEquals(160, history.active(0).size());
        assertEquals(24, history.active(1999).size());
        assertTrue(history.active(2023).isEmpty());
    }

    @Test
    void fourGeneratedFloorsKeepOnlyTheirOwnRoutes() {
        long start = System.nanoTime();
        int probes = 0;
        for (int slot = 0; slot < Pocket.SLOTS; slot++) {
            var current = new Pocket(slot, 0);
            var floor = ARCHITECT.generate(720 + slot, 72 + slot * 11, null, null);
            var graph = new AcousticGraph(current, floor);
            probes += graph.portalCount();
            var room = floor.rooms().getFirst();
            Vec3 ear = new Vec3(current.x() + room.x() + .5, Pocket.BASE_Y + 1.4,
                    current.z() + room.z() + .5);
            assertFalse(graph.hear(ear, ear.add(1024, 0, 0), AcousticMaterial.UNLOADED, 1).routed());
            assertEquals(0, graph.hear(ear, ear.add(1024, 0, 0), AcousticMaterial.UNLOADED, 1).gain());
            var front = graph.probes().getFirst();
            graph.refresh(1, pos -> pos.equals(front) ? AcousticMaterial.WOOD : AcousticMaterial.OPEN);
            assertEquals(1, graph.revision());
        }
        System.out.printf(java.util.Locale.ROOT, "%d concurrent generated footprints, %d probes, initialized %.3f ms%n",
                Pocket.SLOTS, probes, (System.nanoTime() - start) / 1e6);
    }

    @Test
    void generatedFloorSixListenerWorkload() {
        var floor = ARCHITECT.generate(719, 35, null, null);
        long start = System.nanoTime();
        var graph = new AcousticGraph(POCKET, floor);
        double buildMs = (System.nanoTime() - start) / 1e6;
        var centers = floor.rooms().stream().map(AcousticGraphTest::center).toList();
        int events = 12_000;
        double total = 0;
        start = System.nanoTime();
        for (int event = 0; event < events; event++) {
            var origin = centers.get(event % centers.size());
            for (int listener = 0; listener < 6; listener++) {
                total += graph.hear(centers.get((listener * 2 + event / 35) % centers.size()), origin,
                        AcousticMaterial.MASONRY, 1).gain();
            }
        }
        double ms = (System.nanoTime() - start) / 1e6;
        System.out.printf(java.util.Locale.ROOT, "%d rooms, %d portal probes, build %.3f ms, %d route queries %.3f ms%n",
                centers.size(), graph.portalCount(), buildMs, events * 6, ms);
        assertTrue(total > 100);
    }
}
