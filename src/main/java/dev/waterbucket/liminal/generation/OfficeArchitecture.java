package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.corruption.Corruption;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A double-loaded public spine and a secondary circulation loop serving the north wing. */
public record OfficeArchitecture(List<Hall> halls, List<Port> ports, boolean meridian, boolean fitted, boolean finishedOpenings, boolean benchmarkFitOut, boolean refinedVisuals, int revision) {
    public static final int BASE_VERSION = 7;
    public static final int MERIDIAN_VERSION = 8;
    public static final int FITTED_VERSION = 9;
    public static final int FINISHED_VERSION = 10;
    public static final int BENCHMARK_VERSION = 11;
    public static final int REFINED_VERSION = 12;
    public static final int SERVER_VERSION = 13;
    public static final int ELECTRICAL_VERSION = 14;
    public static final int MAINTENANCE_VERSION = 15;
    public static final int SERVICE_VERSION = 16;
    public static final int WASHROOM_VERSION = 17;
    public static final int CONFERENCE_VERSION = 18;
    public static final int INTERLOCK_VERSION = 19;
    public static final int PRINT_SERVICES_VERSION = 20;
    public static final int VERSION = PRINT_SERVICES_VERSION;

    public boolean conference() { return revision >= CONFERENCE_VERSION; }

    public boolean serviceLoop() { return revision >= SERVICE_VERSION; }

    public boolean maintenance() { return revision >= MAINTENANCE_VERSION; }

    public boolean layered() { return revision >= SERVER_VERSION; }
    public boolean switchgear() { return revision >= ELECTRICAL_VERSION; }

    public OfficeArchitecture {
        halls = List.copyOf(halls);
        ports = List.copyOf(ports);
    }

    public record Hall(int left, int north, int right, int south, String name) {}
    public record Port(int room, int x, int z, Facing outward) {}

    private record Bay(RoomTemplate use, int width) {}

    static FloorPlan plan(long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly,
                          Corruption corruption, Random random, boolean meridian, boolean fitted, boolean finishedOpenings, boolean benchmarkFitOut, boolean refinedVisuals, int revision) {
        int left = random.nextInt(3, 8);
        int right = 124 - random.nextInt(5);
        int spine = random.nextInt(43, 55);
        int returnHall = random.nextInt(8, 16);
        int legacyHalf = random.nextBoolean() ? 2 : 3;
        int hallHalf = benchmarkFitOut ? 1 : legacyHalf;
        int leftWing = left + 6;
        int rightWing = right - 6;
        var halls = new ArrayList<>(List.of(
                new Hall(left, spine - hallHalf, right, spine + hallHalf, "Main corridor"),
                new Hall(left, returnHall - 1, right, returnHall + 1, "Secondary corridor"),
                new Hall(left, returnHall, left + 2, spine, "West intersection"),
                new Hall(right - 2, returnHall, right, spine, "East intersection")));
        boolean westStair = random.nextBoolean();
        boolean eastStair = !westStair || random.nextBoolean();
        if (westStair) halls.add(new Hall(left, spine, left + 2, spine + 11, "West stairwell landing"));
        if (eastStair) halls.add(new Hall(right - 2, spine, right, spine + 11, "East stairwell landing"));
        var north = List.of(new Bay(RoomTemplate.OPEN_OFFICE, 28), new Bay(RoomTemplate.PRINT_ROOM, 13),
                new Bay(RoomTemplate.BREAK_ROOM, 19), new Bay(RoomTemplate.RESTROOM, 15),
                new Bay(RoomTemplate.ELECTRICAL, 15), new Bay(RoomTemplate.SERVER_ROOM, 16));
        var south = List.of(new Bay(RoomTemplate.RECEPTION, 22), new Bay(RoomTemplate.CONFERENCE, 20),
                new Bay(RoomTemplate.STORAGE, 10), new Bay(RoomTemplate.PRIVATE_OFFICES, 17),
                new Bay(RoomTemplate.EXECUTIVE_OFFICE, 19), new Bay(RoomTemplate.ELEVATOR_LOBBY, 22));
        if (random.nextBoolean()) north = north.reversed();
        if (random.nextBoolean()) south = south.reversed();

        var rooms = new ArrayList<FloorPlan.Room>();
        var ports = new ArrayList<Port>();
        wing(rooms, ports, north, leftWing, rightWing, spine - hallHalf - 1, returnHall + 2,
                Facing.SOUTH, benchmarkFitOut, revision, depth, forcedCorruption, forcedAnomaly, corruption, random);
        wing(rooms, ports, south, left + (westStair ? 4 : 0), right - (eastStair ? 4 : 0), spine + hallHalf + 1, 91,
                Facing.NORTH, benchmarkFitOut, revision, depth, forcedCorruption, forcedAnomaly, corruption, random);

        // The room graph follows the public corridor. It is also used by existing wayfinding.
        var primary = ports.stream().filter(p -> Math.abs(p.z() - spine) == hallHalf + 1)
                .sorted(java.util.Comparator.comparingInt(Port::x)).toList();
        var passages = new ArrayList<FloorPlan.Passage>();
        for (int i = 1; i < primary.size(); i++) {
            int a = primary.get(i - 1).room(), b = primary.get(i).room();
            passages.add(new FloorPlan.Passage(Math.min(a, b), Math.max(a, b), spine, hallHalf * 2 + 1));
        }
        int entry = room(rooms, RoomTemplate.RECEPTION);
        int exit = room(rooms, RoomTemplate.ELEVATOR_LOBBY);
        return new FloorPlan(seed, depth, Theme.OFFICE, rooms, passages, entry, exit,
                new OfficeObjective(room(rooms, RoomTemplate.ELECTRICAL), exit), new OfficeArchitecture(halls, ports, meridian, fitted, finishedOpenings, benchmarkFitOut, refinedVisuals, revision));
    }

    private static int room(List<FloorPlan.Room> rooms, RoomTemplate use) {
        return rooms.stream().filter(room -> room.template() == use).findFirst().orElseThrow().id();
    }

    private static void wing(List<FloorPlan.Room> rooms, List<Port> ports, List<Bay> bays,
                             int start, int end, int front, int limit, Facing facing, boolean benchmarkFitOut, int revision,
                             int depth, Double forcedCorruption, Anomaly forcedAnomaly,
                             Corruption corruption, Random random) {
        int total = bays.stream().mapToInt(Bay::width).sum();
        int used = 0;
        int lo = start;
        for (var bay : bays) {
            used += bay.width();
            int hi = start + (end - start) * used / total;
            if (used < total) hi += random.nextInt(-1, 2);
            if ((hi - lo) % 2 != 0) hi--;
            boolean northWing = facing == Facing.SOUTH;
            int available = Math.abs(front - limit);
            int length = switch (bay.use()) {
                case STORAGE -> random.nextInt(8, 13);
                case RESTROOM, PRINT_ROOM, PRIVATE_OFFICES -> random.nextInt(12, 19);
                case OPEN_OFFICE -> Math.min(30, available);
                default -> Math.min(available, random.nextInt(20, 27));
            };
            length -= length % 2;
            int x = (lo + hi) / 2;
            int width = hi - lo + 1;
            boolean compactOffice = benchmarkFitOut && bay.use() == RoomTemplate.PRIVATE_OFFICES;
            if (compactOffice) {
                width = 9 + 2 * Math.floorMod(length / 2, 2);
                length = length >= 16 ? 10 : 8;
            }
            // Consume the legacy length draw above so adjacent bays keep their random stream.
            if (revision >= SERVER_VERSION && bay.use() == RoomTemplate.SERVER_ROOM) length = 14;
            if (revision >= ELECTRICAL_VERSION && bay.use() == RoomTemplate.ELECTRICAL) length = 14;
            if (revision >= MAINTENANCE_VERSION && bay.use() == RoomTemplate.STORAGE) length = 14;
            if (revision >= WASHROOM_VERSION && bay.use() == RoomTemplate.RESTROOM) length = 12;
            if (revision >= CONFERENCE_VERSION && bay.use() == RoomTemplate.CONFERENCE) length = 14;
            int z = front + (northWing ? -length / 2 : length / 2);
            int id = rooms.size();
            var effects = corruption.sample(Math.min(depth, 20), forcedCorruption, random);
            var stage = effects.materialShift() ? VisualStage.NEGLECTED : VisualStage.OCCUPIED;
            var anomaly = forcedAnomaly != null && bay.use() == RoomTemplate.EXECUTIVE_OFFICE
                    ? forcedAnomaly : Anomaly.NONE;
            int height = switch (bay.use()) {
                case OPEN_OFFICE -> random.nextInt(5, 7) - (benchmarkFitOut ? 1 : 0);
                case RECEPTION, ELEVATOR_LOBBY -> random.nextInt(5, 7);
                default -> 4;
            };
            rooms.add(new FloorPlan.Room(id, x, z, width, length + 1, height,
                    bay.use(), effects, anomaly, stage));
            int offset = random.nextInt(-2, 3);
            if (compactOffice) offset = offset < 0 ? -2 : 2;
            int portal = x + offset;
            ports.add(new Port(id, portal, front, facing));
            if (northWing && front - length == limit && bay.use() == RoomTemplate.OPEN_OFFICE) {
                ports.add(new Port(id, x + 2, limit, Facing.NORTH));
            }
            lo = hi;
        }
    }

    /** Light emission at the fixture, shared by first build and breaker restoration. */
    public static int mainsLevel(FloorPlan floor, int x, int z) {
        if (floor.architecture() != null && floor.architecture().layered()) {
            if (floor.architecture().serviceLoop()) {
                var hall = floor.architecture().halls().get(1);
                if (z >= hall.north() && z <= hall.south() && x >= hall.left() && x <= hall.right()) return 12;
            }
            for (var room : floor.rooms()) {
                if (x <= room.left() || x >= room.right() || z <= room.north() || z >= room.south()) continue;
                if (room.template() == RoomTemplate.SERVER_ROOM) return 8;
                if (room.template() == RoomTemplate.PRINT_ROOM
                        && floor.architecture().revision() >= PRINT_SERVICES_VERSION) return 10;
                if (room.template() == RoomTemplate.STORAGE && floor.architecture().maintenance()) return 9;
                if (room.template() == RoomTemplate.ELECTRICAL && floor.architecture().switchgear()) return 9;
            }
        }
        return 15;
    }

    public Port primary(int room) {
        return ports.stream().filter(port -> port.room() == room).findFirst().orElseThrow();
    }

    boolean[][] paths() {
        var paths = new boolean[Architect.X_SIZE][Architect.Z_SIZE];
        for (var hall : halls) {
            for (int x = hall.left(); x <= hall.right(); x++) {
                for (int z = hall.north(); z <= hall.south(); z++) paths[x][z] = true;
            }
        }
        return paths;
    }
}
