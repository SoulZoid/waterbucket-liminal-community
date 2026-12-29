package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.generation.FloorPlan.Passage;
import dev.waterbucket.liminal.generation.FloorPlan.Room;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Builds connected neighborhoods first, then assigns room programs and corruption. */
public final class Architect {
    public static final int COLUMNS = 4;
    public static final int ROWS = 3;
    public static final int CELL = 32;
    public static final int X_SIZE = COLUMNS * CELL;
    public static final int Z_SIZE = ROWS * CELL;
    public static final int HEIGHT = 12;
    private static final int ROOMS = COLUMNS * ROWS;

    private final Corruption corruption;
    private final AnomalyPolicy anomalies;

    public Architect(Corruption corruption, AnomalyPolicy anomalies) {
        this.corruption = corruption;
        this.anomalies = anomalies;
    }

    public FloorPlan generate(long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly) {
        Random random = new Random(mix(seed, depth));
        Theme theme = random.nextDouble() < (depth == 0 ? .85 : .5) ? Theme.OFFICE : Theme.HOTEL;
        List<Passage> candidates = new ArrayList<>();
        for (int id = 0; id < ROOMS; id++) {
            if (id % COLUMNS < COLUMNS - 1) {
                candidates.add(new Passage(id, id + 1, 0, 3));
            }
            if (id / COLUMNS < ROWS - 1) {
                candidates.add(new Passage(id, id + COLUMNS, 0, 3));
            }
        }
        Collections.shuffle(candidates, random);
        int[] labels = new int[ROOMS];
        Arrays.setAll(labels, index -> index);
        List<Passage> passages = new ArrayList<>();
        List<Passage> shortcuts = new ArrayList<>();
        for (Passage edge : candidates) {
            int from = labels[edge.a()];
            int to = labels[edge.b()];
            if (from == to) {
                shortcuts.add(edge);
                continue;
            }
            for (int i = 0; i < labels.length; i++) {
                if (labels[i] == to) {
                    labels[i] = from;
                }
            }
            passages.add(edge);
        }
        passages.addAll(shortcuts.subList(0, random.nextInt(2, 5)));
        int entry = random.nextBoolean() ? 0 : (ROWS - 1) * COLUMNS;
        int[] distances = distances(entry, passages);
        int exit = 0;
        for (int i = 1; i < ROOMS; i++) {
            if (distances[i] > distances[exit]) {
                exit = i;
            }
        }

        List<Room> rooms = new ArrayList<>();
        int forcedRoom = entry != 1 && exit != 1 ? 1 : 2;
        for (int id = 0; id < ROOMS; id++) {
            int roomId = id;
            int degree = (int) passages.stream().filter(edge -> edge.connects(roomId)).count();
            var effects = corruption.sample(depth, forcedCorruption, random);
            RoomTemplate template = id == entry ? RoomTemplate.ARRIVAL
                    : id == exit ? RoomTemplate.DEPARTURE : RoomTemplate.choose(theme, degree, random);
            int x = id % COLUMNS * CELL + CELL / 2;
            int z = id / COLUMNS * CELL + CELL / 2;
            if (effects.skewed()) {
                x += random.nextInt(-2, 3);
                z += random.nextInt(-2, 3);
            }
            var family = NativeRoom.family(seed, id, entry, exit);
            int profile = Math.floorMod(mix(seed, depth + id), 3);
            int width = switch (family) {
                case OFFICE -> template.width + (effects.stretched() ? 4 : 0);
                case TUNNEL -> 9 + profile * 2;
                case POOL -> 17 + profile * 2;
                case STAIR -> 11 + profile * 2;
            };
            int length = switch (family) {
                case OFFICE -> template.length + (effects.skewed() ? 2 : 0);
                case TUNNEL -> 19 + profile * 2;
                case POOL -> 17 + ((profile + 1) % 3) * 2;
                case STAIR -> 15 + profile * 2;
            };
            VisualStage stage = VisualStage.choose(depth, forcedCorruption, effects.pristine(),
                    Math.floorMod((int) (mix(seed, depth) >>> (id * 5 % 50)), 13) - 6);
            int height = switch (family) {
                case OFFICE -> Math.min(HEIGHT - 1, template.height + (effects.stretched() ? 2 : 0)
                        + (stage == VisualStage.INVERTED && id != entry ? 3 : 0));
                case TUNNEL -> 4 + profile % 2;
                case POOL -> 6 + profile;
                case STAIR -> 5 + profile;
            };
            Anomaly anomaly = id == forcedRoom && forcedAnomaly != null ? forcedAnomaly
                    : id == entry || id == exit || forcedAnomaly == Anomaly.NONE ? Anomaly.NONE
                    : anomalies.select(theme, depth, effects.anomalous(), random);
            rooms.add(new Room(id, x, z, width, length, height, template, effects, anomaly, stage));
        }
        List<Passage> finished = passages.stream().map(edge -> {
            Room a = rooms.get(edge.a());
            Room b = rooms.get(edge.b());
            boolean horizontal = edge.b() - edge.a() == 1;
            int gapStart = horizontal ? a.right() : a.south();
            int gapEnd = horizontal ? b.left() : b.north();
            int bend = (gapStart + gapEnd) / 2;
            return new Passage(edge.a(), edge.b(), bend, random.nextBoolean() ? 3 : 5);
        }).toList();
        return new FloorPlan(seed, depth, theme, rooms, finished, entry, exit, null);
    }

    public FloorPlan commercialOffice(long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly) {
        return commercialOffice(seed, depth, forcedCorruption, forcedAnomaly, OfficeArchitecture.VERSION);
    }

    public FloorPlan commercialOffice(long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly,
                                      boolean meridian) {
        return commercialOffice(seed, depth, forcedCorruption, forcedAnomaly,
                meridian ? OfficeArchitecture.VERSION : OfficeArchitecture.BASE_VERSION);
    }

    public FloorPlan commercialOffice(long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly,
                                      int geometry) {
        return OfficeArchitecture.plan(seed, depth, forcedCorruption, forcedAnomaly, corruption,
                new Random(mix(seed, depth)), geometry >= OfficeArchitecture.MERIDIAN_VERSION,
                geometry >= OfficeArchitecture.FITTED_VERSION, geometry >= OfficeArchitecture.FINISHED_VERSION,
                geometry >= OfficeArchitecture.BENCHMARK_VERSION && depth == 0, geometry >= OfficeArchitecture.REFINED_VERSION,
                geometry);
    }

    /** The public spine and its back-of-house loop are connected before corruption. */
    public FloorPlan office(long seed, int depth, Double forcedCorruption, Anomaly forcedAnomaly) {
        Random random = new Random(mix(seed, depth));
        List<Passage> passages = List.of(
                edge(0, 1), edge(1, 2), edge(2, 3), edge(0, 4), edge(1, 5),
                edge(4, 5), edge(5, 6), edge(6, 7), edge(4, 8), edge(8, 9),
                edge(9, 10), edge(6, 10), edge(10, 11), edge(7, 11));
        List<RoomTemplate> programs = new ArrayList<>(List.of(RoomTemplate.RECEPTION,
                RoomTemplate.OPEN_OFFICE, RoomTemplate.CONFERENCE, RoomTemplate.PRIVATE_OFFICES,
                RoomTemplate.SECURITY, RoomTemplate.OPEN_OFFICE, RoomTemplate.BREAK_ROOM,
                RoomTemplate.RECORDS, RoomTemplate.ELECTRICAL, RoomTemplate.SERVER_ROOM,
                RoomTemplate.SERVICE_HALL, RoomTemplate.ELEVATOR_LOBBY));
        if (random.nextBoolean()) Collections.swap(programs, 8, 9);
        if (random.nextBoolean()) Collections.swap(programs, 2, 3);
        boolean pristine = depth >= 4 && forcedCorruption == null && random.nextInt(9) == 0;
        int architecturalDepth = (int) Math.min(96, depth * 9L);
        List<Room> rooms = new ArrayList<>();
        for (int id = 0; id < programs.size(); id++) {
            RoomTemplate program = programs.get(id);
            boolean serviceEquipment = program == RoomTemplate.ELECTRICAL || id == 11;
            var effects = pristine || serviceEquipment ? Corruption.NONE.sample(0, 0.0, random)
                    : corruption.sample(architecturalDepth, forcedCorruption, random);
            var stage = serviceEquipment || pristine ? VisualStage.OCCUPIED : VisualStage.choose(
                    architecturalDepth, forcedCorruption, effects.pristine(), random.nextInt(-2, 3));
            Anomaly anomaly = id == 3 && forcedAnomaly != null ? forcedAnomaly : Anomaly.NONE;
            rooms.add(new Room(id, id % COLUMNS * CELL + CELL / 2, id / COLUMNS * CELL + CELL / 2,
                    id == 0 ? 21 : program.width, id == 0 ? 19 : program.length,
                    Math.min(HEIGHT - 1, program.height + (stage == VisualStage.INVERTED ? 3 : 0)),
                    program, effects, anomaly, stage));
        }
        List<Passage> finished = passages.stream().map(edge -> {
            Room a = rooms.get(edge.a());
            Room b = rooms.get(edge.b());
            boolean horizontal = edge.b() - edge.a() == 1;
            return new Passage(edge.a(), edge.b(),
                    horizontal ? (a.right() + b.left()) / 2 : (a.south() + b.north()) / 2, edge.width());
        }).toList();
        return new FloorPlan(seed, depth, Theme.OFFICE, rooms, finished, 0, 11,
                new OfficeObjective(programs.indexOf(RoomTemplate.ELECTRICAL), 11));
    }

    private static Passage edge(int a, int b) {
        return new Passage(a, b, 0, 5);
    }

    private static int[] distances(int entry, List<Passage> passages) {
        int[] result = new int[ROOMS];
        Arrays.fill(result, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(entry);
        result[entry] = 0;
        while (!queue.isEmpty()) {
            int room = queue.removeFirst();
            for (Passage edge : passages) {
                if (edge.connects(room) && result[edge.other(room)] < 0) {
                    int next = edge.other(room);
                    result[next] = result[room] + 1;
                    queue.addLast(next);
                }
            }
        }
        return result;
    }

    private static long mix(long seed, int depth) {
        long mixed = seed + 0x9E3779B97F4A7C15L * (depth + 1L);
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        return mixed ^ (mixed >>> 31);
    }
}
