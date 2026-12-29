package dev.waterbucket.liminal.generation;

import static org.junit.jupiter.api.Assertions.*;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class CommercialOfficeTest {
    private final Architect architect = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);

    @Test
    void meetingRoomScreenSurvivesRemovalOfTableAndSeats() {
        for (int seed = 700; seed <= 732; seed++) {
            var floor = architect.commercialOffice(seed, 0, null, null);
            var prior = architect.commercialOffice(seed, 0, null, null, 17);
            assertEquals(prior.architecture().ports(), floor.architecture().ports());
            var shell = Blueprint.of(floor, true, RoomAssembly.SHELL);
            for (var room : floor.rooms()) {
                if (room.template() != RoomTemplate.CONFERENCE) {
                    assertEquals(prior.rooms().get(room.id()), room);
                    continue;
                }
                var meeting = assertInstanceOf(MeetingRoom.class, RoomAssembly.plan(floor, room));
                assertEquals(15, room.length());
                assertEquals(room.z()+1, meeting.tableZ());
                var fixed = meeting.components(RoomAssembly.SHELL);
                assertEquals(5, fixed.stream().filter(p -> p.model().equals("projection")).count());
                assertTrue(fixed.stream().noneMatch(p -> p.model().equals("minutes")));
                for (var part : fixed)
                    assertEquals(Surface.OFFICE_PAINT, shell.get(part.x(), part.y(), part.z()+1));
                for (int z = room.north()+1; z <= room.south()-2; z++)
                    assertTrue(walkable(shell, room.x()+3, z));
            }
        }
    }

    @Test
    void serviceRouteKeepsTallClearanceAndWetWallsBackThePlumbing() {
        for (int seed = 700; seed <= 732; seed++) {
            var floor = architect.commercialOffice(seed, 0, null, null, OfficeArchitecture.WASHROOM_VERSION);
            var old = architect.commercialOffice(seed, 0, null, null, 15);
            assertEquals(old.architecture().ports(), floor.architecture().ports());
            var shell = Blueprint.of(floor, true, RoomAssembly.SHELL);
            var complete = Blueprint.of(floor);
            var route = ServiceCorridor.plan(floor);
            var hall = route.hall();
            assertEquals(Surface.AIR, shell.get(route.alcove(), 1, hall.north()-2));
            assertEquals(Surface.CLEANING_CART, complete.get(route.alcove(), 1, hall.north()-2));
            for (int x = hall.left(); x <= hall.right(); x++) {
                for (int z = hall.north()+1; z <= hall.south(); z++) {
                    assertEquals(12, OfficeArchitecture.mainsLevel(floor, x, z));
                    for (int y = 1; y <= 3; y++) assertTrue(shell.get(x, y, z).clearLane());
                }
            }
            for (var room : floor.rooms()) {
                if (room.template() != RoomTemplate.RESTROOM) {
                    assertEquals(old.rooms().get(room.id()), room);
                    continue;
                }
                var wash = assertInstanceOf(Washroom.class, RoomAssembly.plan(floor, room));
                assertEquals(13, room.length());
                assertTrue(wash.components(RoomAssembly.SHELL).stream()
                        .allMatch(part -> part.model().startsWith("partition")));
                for (var part : wash.components(RoomAssembly.COMPLETE)) {
                    if (part.model().equals("wc_pan"))
                        assertEquals(Surface.CERAMIC_WALL, shell.get(part.x(), 1, part.z()-wash.step()));
                    if (part.model().equals("basin_base"))
                        assertEquals(Surface.CERAMIC_WALL, shell.get(part.x()+1, 1, part.z()));
                }
            }
        }
    }

    @Test
    void maintenancePreservesAdjacentBaysAndKeepsWorkAisleClear() {
        for (int seed = 700; seed <= 732; seed++) {
            var floor = architect.commercialOffice(seed, 0, null, null, OfficeArchitecture.MAINTENANCE_VERSION);
            var previous = architect.commercialOffice(seed, 0, null, null, 14);
            assertEquals(previous.architecture().ports(), floor.architecture().ports());
            var shell = Blueprint.of(floor);
            for (var room : floor.rooms()) {
                var old = previous.rooms().get(room.id());
                if (room.template() != RoomTemplate.STORAGE) {
                    assertEquals(old, room);
                    continue;
                }
                assertNull(RoomAssembly.plan(previous, old));
                var bay = assertInstanceOf(MaintenanceBay.class, RoomAssembly.plan(floor, room));
                assertEquals(15, room.length());
                assertEquals(9, OfficeArchitecture.mainsLevel(floor, room.x(), room.z()));
                for (int z = room.north()+1; z < room.south()-4; z++)
                    for (int y = 1; y <= 2; y++) assertTrue(shell.get(room.x(), y, z).clearLane());
                for (int z = bay.riser(); z <= bay.riser()+1; z++) {
                    assertEquals(Surface.METAL_GRID, shell.get(room.right()-2, 0, z));
                    for (int y = 1; y <= 3; y++)
                        assertEquals(Surface.VERTICAL_PIPE, shell.get(room.right()-2, y, z));
                }
                for (var part : bay.components(RoomAssembly.COMPLETE))
                    assertTrue(shell.get(part.x(), part.y(), part.z()).clearLane());
            }
        }
    }

    @Test
    void switchgearFeedsBothBanksFromTheRealBreaker() {
        for (int seed = 710; seed <= 730; seed++) {
            var floor = architect.commercialOffice(seed, 0, null, null, OfficeArchitecture.ELECTRICAL_VERSION);
            var previous = architect.commercialOffice(seed, 0, null, null, 13);
            assertFalse(previous.architecture().switchgear());
            assertEquals(previous.architecture().ports(), floor.architecture().ports());
            var shell = Blueprint.of(floor);
            var breaker = floor.objective().control(floor, OfficeObjective.Control.BREAKER);
            var room = floor.rooms().get(floor.objective().electrical());
            var parts = OfficeFixtures.layout(floor);
            assertEquals(Surface.OFFICE_CONTROL, shell.get(breaker.x(), 1, breaker.z()));
            assertTrue(parts.contains(new OfficeFixtures("bus_feed", breaker.x(), 2, breaker.z(), Facing.NORTH)));
            assertTrue(parts.contains(new OfficeFixtures("bus_bend", breaker.x(), 3, breaker.z(), Facing.NORTH)));
            var run = SwitchRoom.plan(floor, room);
            for (int dx = run.left(); dx <= run.right(); dx++) {
                int x = room.x()+dx;
                String model = dx == run.left() ? "bus_left" : dx == run.right() ? "bus_right"
                        : x == breaker.x() ? "bus_tee" : dx == -1 ? "bus_branch" : "bus_straight";
                assertTrue(parts.contains(new OfficeFixtures(model, x, 3, breaker.z()+1, Facing.NORTH)));
            }
            for (int side : new int[]{run.left(), run.right()}) {
                int x = room.x()+side;
                for (int z = room.z()-4; z <= room.z()+4; z++) {
                    assertTrue(parts.contains(new OfficeFixtures(z == room.z()+4 ? "bus_end" : "bus_tap",
                            x, 3, z, Facing.NORTH)));
                    assertEquals(Surface.SWITCH_MAT, shell.get(x-Integer.signum(side), 0, z));
                    assertFalse(shell.get(x+Integer.signum(side), 1, z).clearLane());
                }
            }
            for (var original : previous.rooms()) {
                if (original.template() != RoomTemplate.ELECTRICAL) assertEquals(original, floor.rooms().get(original.id()));
            }
        }
    }

    @Test
    void serverLaddersReachRisersAndLeaveTheEntranceClear() {
        var variants = new HashSet<String>();
        for (int seed = 700; seed < 732; seed++) {
            var floor = architect.commercialOffice(seed, 0, null, null);
            var shell = Blueprint.of(floor);
            var room = floor.rooms().stream().filter(r -> r.template() == RoomTemplate.SERVER_ROOM)
                    .findFirst().orElseThrow();
            var suite = ServerSuite.plan(floor, room);
            variants.add(suite.chaseSide() + "/" + suite.stagger());
            var parts = OfficeFixtures.layout(floor);
            assertEquals(parts, OfficeFixtures.layout(floor));
            assertTrue(parts.stream().noneMatch(f -> f.model().equals("network_tray")));
            assertEquals(8, OfficeArchitecture.mainsLevel(floor, room.x(), room.z()));
            assertEquals(15, OfficeArchitecture.mainsLevel(floor, room.x(), room.south()));
            // The 1190 mm fixture occupies its central voxel and both neighbouring cells.
            for (var lamp : MeridianArchitecture.lamps(floor)) {
                if (lamp.x() != room.x() || lamp.z() <= room.north() || lamp.z() >= room.south()) continue;
                for (int i = -1; i <= 1; i++) {
                    int x = lamp.x() + (lamp.turn() == 0 ? i : 0);
                    int z = lamp.z() + (lamp.turn() == 1 ? i : 0);
                    assertTrue(parts.stream().noneMatch(f -> f.x() == x && f.z() == z && f.y() == 3));
                }
            }
            for (int row : new int[]{-3, 0, 3}) {
                int z = room.z() + row;
                int side = suite.chaseSide();
                int shaft = room.x() + side * (room.width()/2 - 1);
                for (int y = 1; y <= 3; y++) assertEquals(Surface.PATCH_RISER, shell.get(shaft, y, z));
                for (int x = shaft-side; x > room.left() && x < room.right(); x -= side) {
                    int column = x;
                    var cable = parts.stream().filter(f -> f.x() == column && f.z() == z && f.y() == 3)
                            .findFirst().orElseThrow();
                    boolean rack = parts.contains(new OfficeFixtures("switch_top", x, 2, z, row == 3 ? Facing.SOUTH : Facing.NORTH));
                    assertEquals(rack ? "data_drop" : "data_bridge", cable.model());
                    assertEquals(rack, shell.get(x, 0, row == 3 ? z+1 : z-1) == Surface.ACCESS_RETURN);
                    if (x == room.x()) assertFalse(rack);
                }
            }
        }
        assertEquals(4, variants.size());
    }

    @Test
    void versionTwelveRetainsItsRoomAndFixtureLayout() {
        var legacy = architect.commercialOffice(722, 0, null, null, 12);
        var current = architect.commercialOffice(722, 0, null, null, 13);
        assertTrue(legacy.architecture().refinedVisuals());
        assertFalse(legacy.architecture().layered());
        assertTrue(LiftLayout.installed(legacy));
        assertEquals(legacy.architecture().ports(), current.architecture().ports());
        assertEquals(24, OfficeFixtures.layout(legacy).stream().filter(f -> f.model().equals("network_tray")).count());
        for (var room : legacy.rooms()) {
            if (room.template() != RoomTemplate.SERVER_ROOM) assertEquals(room, current.rooms().get(room.id()));
        }
        assertWalkable(legacy, Blueprint.of(legacy));
    }

    @Test
    void printServiceShellKeepsTheCartAisleClear() {
        var floor = architect.commercialOffice(722, 0, null, null);
        var older = architect.commercialOffice(722, 0, null, null, OfficeArchitecture.INTERLOCK_VERSION);
        var print = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.PRINT_ROOM).findFirst().orElseThrow();
        var empty = Blueprint.of(floor, false, RoomAssembly.SHELL);
        assertEquals(older.architecture().ports(), floor.architecture().ports());
        assertEquals(older.rooms(), floor.rooms());
        assertNull(RoomAssembly.plan(older, print));
        assertEquals(Surface.LINOLEUM, empty.get(print.right() - 3, 0, print.z()));
        assertEquals(Surface.AIR_HANDLER, empty.get(print.right() - 1, 3, print.z()));
        assertTrue(empty.get(print.x(), 1, print.z()).clearLane());
        assertTrue(empty.get(print.x(), 2, print.z()).clearLane());
        assertTrue(empty.get(print.x(), 3, print.z()).clearLane());
    }

    @Test
    void everyProgramAndPortalReachableAcrossSeedsAndDepths() {
        var layouts = new HashSet<OfficeArchitecture>();
        var compressorSlots = new HashSet<Integer>();
        int count = Boolean.getBoolean("waterbucket_liminal.expedition_sweep") ? 2048 : 160;
        for (int i = 0; i < count; i++) {
            var floor = architect.commercialOffice(i % 2 == 0 ? i : -i, i % 35, null, null);
            layouts.add(floor.architecture());
            assertEquals(12, floor.rooms().stream().map(FloorPlan.Room::template).distinct().count());
            var server = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.SERVER_ROOM).findFirst().orElseThrow();
            var prime = DispatchStation.layout(floor).stream().filter(station -> station.id().equals("prime")).findFirst().orElseThrow();
            assertEquals(server.z() - 6, prime.z());
            compressorSlots.add(Math.abs(prime.x() - server.x()));
            assertWalkable(floor, Blueprint.of(floor));
        }
        assertEquals(count, layouts.size());
        assertEquals(java.util.Set.of(0, 1, 2), compressorSlots);
    }

    @Test
    void meridianLightingUsesCeilingRowsAndPreservesOldBlueprints() {
        var floor = architect.commercialOffice(719, 0, null, null);
        var legacy = architect.commercialOffice(719, 0, null, null, false);
        var prior = architect.commercialOffice(719, 0, null, null, OfficeArchitecture.FINISHED_VERSION);
        assertEquals(legacy.rooms(), prior.rooms());
        var study = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.PRIVATE_OFFICES)
                .findFirst().orElseThrow();
        assertTrue(study.width() <= 11 && study.length() <= 11);
        assertEquals(legacy.passages(), prior.passages());
        var front = floor.architecture().primary(study.id());
        assertTrue(MeridianArchitecture.windows(floor).stream().anyMatch(window ->
                window.z() == front.z() && window.left() > study.left() && window.left() + window.width() <= study.right()));
        assertEquals(3, floor.architecture().halls().getFirst().south() - floor.architecture().halls().getFirst().north() + 1);
        var shell = Blueprint.of(floor);
        var open = floor.rooms().stream().filter(room -> room.template() == RoomTemplate.OPEN_OFFICE)
                .findFirst().orElseThrow();
        assertEquals(Surface.CEILING_TILE, shell.get(open.x(), open.height(), open.z()));
        assertEquals(Surface.OFFICE_PAINT, shell.get(open.left(), open.height(), open.z()));
        assertEquals(Surface.OFFICE_PAINT, shell.get(open.right(), open.height(), open.z()));
        var main = floor.architecture().halls().getFirst();
        var lamps = MeridianArchitecture.lamps(floor).stream()
                .filter(lamp -> lamp.z() == (main.north() + main.south()) / 2 && lamp.turn() == 0).toList();
        assertTrue(lamps.size() > 10);
        for (int i = 1; i < lamps.size(); i++) assertEquals(6, lamps.get(i).x() - lamps.get(i - 1).x());
        for (var lamp : MeridianArchitecture.lamps(floor)) {
            assertEquals(Surface.OFFICE_LIGHT_SOURCE, shell.get(lamp.x() + (lamp.turn() == 1 ? 1 : 0),
                    lamp.ceiling() - 1, lamp.z() + (lamp.turn() == 0 ? 1 : 0)));
        }
        assertEquals(2, shell.occupied().stream().filter(voxel -> voxel.surface() == Surface.OFFICE_FIXTURE).count());
        for (int id : java.util.List.of(floor.entry(), floor.exit())) {
            var lift = LiftLayout.at(floor, id);
            assertEquals(Surface.OFFICE_FIXTURE, shell.get(lift.x(), 3, lift.z() + 2));
        }
        assertTrue(Blueprint.of(legacy).occupied().stream().anyMatch(voxel -> voxel.surface() == Surface.OFFICE_FIXTURE));
        assertTrue(MeridianArchitecture.mounts(legacy).isEmpty());
    }

    @Test
    void exportFiveReviewedSeedsAndMeasurePlanning() throws Exception {
        String destination = System.getenv("LIMINAL_OFFICE_REVIEW");
        for (long seed : new long[]{42, 719, 2087, 5719, 8128}) {
            long started = System.nanoTime();
            var floor = architect.commercialOffice(seed, 0, null, null);
            var blocks = Blueprint.of(floor);
            var occupied = blocks.occupied();
            double elapsed = (System.nanoTime() - started) / 1_000_000.0;
            assertEquals(floor, architect.commercialOffice(seed, 0, null, null));
            assertEquals(occupied, Blueprint.of(floor).occupied());
            assertWalkable(floor, blocks);
            if (destination != null) {
                Path directory = Files.createDirectories(Path.of(destination));
                Files.writeString(directory.resolve("office-" + seed + ".svg"), draw(floor, blocks));
                System.out.printf(java.util.Locale.ROOT, "Office seed %d: %.2f ms planning and raster, %d blocks%n",
                        seed, elapsed, occupied.size());
            }
        }
    }

    private static boolean walkable(Blueprint blueprint, int x, int z) {
        return blueprint.get(x, 0, z) != Surface.AIR && blueprint.get(x, 1, z).clearLane()
                && blueprint.get(x, 2, z).clearLane();
    }

    private static void assertWalkable(FloorPlan floor, Blueprint blueprint) {
        if (LiftLayout.installed(floor)) {
            var fixtures = OfficeFixtures.layout(floor);
            assertEquals(1, fixtures.stream().filter(f -> f.model().equals("extension")).count());
            assertEquals(1, fixtures.stream().filter(f -> f.model().equals("minutes")).count());
            var restroom = floor.rooms().stream().filter(r -> r.template() == RoomTemplate.RESTROOM).findFirst().orElseThrow();
            assertEquals(restroom.width() >= 15 ? 3 : 2, fixtures.stream().filter(f -> f.model().equals("wc_pan")).count());
            if (floor.architecture().layered()) {
                assertEquals(fixtures.stream().filter(f -> f.model().equals("switch_base")).count(),
                        fixtures.stream().filter(f -> f.model().equals("data_drop")).count());
            } else assertEquals(24, fixtures.stream().filter(f -> f.model().equals("network_tray")).count());
            if (floor.architecture().switchgear()) {
                assertEquals(16, fixtures.stream().filter(f -> f.model().equals("bus_tap")).count());
                assertEquals(2, fixtures.stream().filter(f -> f.model().equals("bus_end")).count());
            } else assertEquals(18, fixtures.stream().filter(f -> f.model().equals("power_tray")).count());
            for (var part : fixtures) {
                assertEquals(Surface.AIR, blueprint.get(part.x(), part.y(), part.z()), part.toString());
                if (part.model().equals("data_bridge")) assertEquals(Surface.TECH_GRID, blueprint.get(part.x(), 4, part.z()));
                else if (part.model().startsWith("bus_") && part.y() == 3)
                    assertEquals(Surface.SWITCH_DECK, blueprint.get(part.x(), 4, part.z()));
                else assertNotEquals(Surface.AIR, blueprint.get(part.x(), part.y()-1, part.z()), part.toString());
                // Conservatively reserve the entire voxel, including table leg clearance.
                blueprint.set(part.x(), part.y(), part.z(), Surface.INDUSTRIAL_STEEL);
            }
        }
        var seen = new boolean[Architect.X_SIZE * Architect.Z_SIZE];
        var queue = new ArrayDeque<Integer>();
        var entry = floor.rooms().get(floor.entry());
        visit(blueprint, seen, queue, entry.x(), entry.z());
        while (!queue.isEmpty()) {
            int next = queue.removeFirst();
            int x = next / Architect.Z_SIZE, z = next % Architect.Z_SIZE;
            visit(blueprint, seen, queue, x - 1, z);
            visit(blueprint, seen, queue, x + 1, z);
            visit(blueprint, seen, queue, x, z - 1);
            visit(blueprint, seen, queue, x, z + 1);
        }
        if (LiftLayout.installed(floor)) {
            for (var fixture : OfficeFixtures.layout(floor)) {
                switch (fixture.model()) {
                    case "wc_pan", "basin_base", "rack_base", "switch_base", "transformer_base", "distribution_base", "extension" -> { }
                    default -> { continue; }
                }
                int x = fixture.x(), z = fixture.z();
                switch (fixture.face()) {
                    case WEST -> x--;
                    case EAST -> x++;
                    case NORTH -> z--;
                    case SOUTH -> z++;
                }
                assertTrue(seen[x * Architect.Z_SIZE + z], () -> floor.seed() + " " + fixture);
            }
            var occupied = new HashSet<Integer>();
            var directory = OfficeDirectory.layout(floor);
            assertEquals(2, directory.stream().filter(d -> d.model().startsWith("index_")).count());
            for (var sign : directory) {
                int dz = sign.facing() == Facing.NORTH ? -1 : 1;
                assertTrue(occupied.add(sign.x() * Architect.Z_SIZE + sign.z()), sign.toString());
                assertEquals(Surface.AIR, blueprint.get(sign.x(), 2, sign.z()), sign.toString());
                assertFalse(blueprint.get(sign.x(), 2, sign.z() - dz).clearLane(), sign.toString());
                assertTrue(seen[sign.x() * Architect.Z_SIZE + sign.z() + dz], sign.toString());
            }
            for (var station : DispatchStation.layout(floor)) {
                int x = station.x(), z = station.z(), dz = station.facing() == Facing.NORTH ? -1 : 1;
                String description = floor.seed() + " " + station;
                assertTrue(occupied.add(x * Architect.Z_SIZE + z), description);
                assertEquals(Surface.AIR, blueprint.get(x, 2, z), description);
                assertFalse(blueprint.get(x, 2, z - dz).clearLane(), description);
                assertTrue(seen[x * Architect.Z_SIZE + z + dz], description);
            }
        }
        for (var port : floor.architecture().ports()) {
            assertTrue(seen[port.x() * Architect.Z_SIZE + port.z()], () -> floor.seed() + " " + port);
            assertTrue(seen[(port.x() + 1) * Architect.Z_SIZE + port.z()], () -> floor.seed() + " " + port);
        }
        for (var hall : floor.architecture().halls()) {
            assertTrue(seen[((hall.left() + hall.right()) / 2) * Architect.Z_SIZE + (hall.north() + hall.south()) / 2],
                    hall.name());
        }
        for (var room : floor.rooms()) {
            assertTrue(seen[room.x() * Architect.Z_SIZE + room.z()], () -> floor.seed() + " " + room.template());
        }
        for (int x = 1; x < Architect.X_SIZE - 1; x++) {
            for (int z = 1; z < Architect.Z_SIZE - 1; z++) {
                if (!seen[x * Architect.Z_SIZE + z]) continue;
                for (int[] delta : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                    int nx = x + delta[0], nz = z + delta[1];
                    assertFalse(blueprint.get(nx, 0, nz) == Surface.AIR
                                    && blueprint.get(nx, 1, nz).clearLane() && blueprint.get(nx, 2, nz).clearLane(),
                            () -> floor.seed() + " shell gap at " + nx + "," + nz);
                }
            }
        }
    }

    private static void visit(Blueprint blocks, boolean[] seen, ArrayDeque<Integer> queue, int x, int z) {
        if (x < 0 || z < 0 || x >= Architect.X_SIZE || z >= Architect.Z_SIZE) return;
        int index = x * Architect.Z_SIZE + z;
        if (seen[index] || !walkable(blocks, x, z)) return;
        seen[index] = true;
        queue.addLast(index);
    }

    private static String draw(FloorPlan floor, Blueprint blocks) {
        var svg = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='1536' height='1224' viewBox='-3 -8 134 107'>\n");
        svg.append("<rect x='-3' y='-8' width='134' height='107' fill='#f6f4ed'/>\n");
        label(svg, 64, -3, "Waterbucket Liminal · Office " + floor.seed(), "3.5");
        for (var hall : floor.architecture().halls()) {
            rect(svg, hall.left(), hall.north(), hall.right() - hall.left() + 1,
                    hall.south() - hall.north() + 1, "#d4ded9");
        }
        for (var room : floor.rooms()) {
            rect(svg, room.left(), room.north(), room.width(), room.length(), "#bad0df");
            rect(svg, room.left() + 1, room.north() + 1, room.width() - 2, room.length() - 2, "#edf4f7");
            for (int x = room.left() + 1; x < room.right(); x++) {
                for (int z = room.north() + 1; z < room.south(); z++) {
                    if (!blocks.get(x, 1, z).clearLane()) rect(svg, x, z, 1, 1, "#859ba8");
                }
            }
            var words = room.template().name().toLowerCase(java.util.Locale.ROOT).split("_");
            for (int i = 0; i < words.length; i++) label(svg, room.x() + .5, room.z() - 1 + i * 1.8, words[i], "1.7");
        }
        for (var port : floor.architecture().ports()) rect(svg, port.x(), port.z(), 2, 1, "#448678");
        for (var hall : floor.architecture().halls().subList(0, 2)) {
            label(svg, (hall.left() + hall.right()) / 2.0, (hall.north() + hall.south()) / 2.0 + 1,
                    hall.name(), "2");
        }
        label(svg, 64, 96, "North ↑   ·   Doorways in green   ·   Fixed fixtures in slate   ·   1 grid unit per block", "2");
        return svg.append("</svg>\n").toString();
    }

    private static void rect(StringBuilder svg, int x, int z, int width, int length, String fill) {
        svg.append("<rect x='%d' y='%d' width='%d' height='%d' fill='%s'/>\n".formatted(x, z, width, length, fill));
    }

    private static void label(StringBuilder svg, double x, double z, String text, String size) {
        svg.append("<text x='%s' y='%s' text-anchor='middle' font-family='sans-serif' font-size='%s' fill='#203c47'>%s</text>\n"
                .formatted(x, z, size, text));
    }
}
