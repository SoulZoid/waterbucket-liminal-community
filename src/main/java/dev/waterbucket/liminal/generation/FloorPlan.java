package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.corruption.Corruption.RoomEffects;
import java.util.List;

public record FloorPlan(long seed, int depth, Theme theme, List<Room> rooms,
                        List<Passage> passages, int entry, int exit, OfficeObjective objective,
                        OfficeArchitecture architecture) {
    public FloorPlan(long seed, int depth, Theme theme, List<Room> rooms, List<Passage> passages,
                     int entry, int exit, OfficeObjective objective) {
        this(seed, depth, theme, rooms, passages, entry, exit, objective, null);
    }

    public FloorPlan {
        rooms = List.copyOf(rooms);
        passages = List.copyOf(passages);
    }

    public record Room(int id, int x, int z, int width, int length, int height,
                       RoomTemplate template, RoomEffects effects, Anomaly anomaly, VisualStage stage) {
        public int left() { return x - width / 2; }
        public int right() { return x + width / 2; }
        public int north() { return z - length / 2; }
        public int south() { return z + length / 2; }

        public boolean hasFacade() {
            return stage == VisualStage.INVERTED && effects.fractured() && width >= 15 && height >= 8 && id % 2 == 0;
        }
    }

    public record Passage(int a, int b, int bend, int width) {
        public boolean connects(int room) { return a == room || b == room; }
        public int other(int room) { return a == room ? b : a; }
    }
}
