package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.corruption.Corruption;
import java.util.List;

/** Single-room developer fixture for checking real travel without adding a playable theme. */
public final class DirectorFixture {
    public static final String GENERATOR = "director_fixture";

    private DirectorFixture() {}

    public static FloorPlan plan(long seed, int depth) {
        var effects = new Corruption.RoomEffects(false, false, false, false, false, false, false, false);
        var room = new FloorPlan.Room(0, 16, 16, 17, 17, 5, RoomTemplate.ELEVATOR_LOBBY,
                effects, Anomaly.NONE, VisualStage.OCCUPIED);
        var plan = new OfficeArchitecture(List.of(), List.of(), false, false, true, false, true, 0);
        return new FloorPlan(seed, depth, Theme.OFFICE, List.of(room), List.of(), 0, 0, new OfficeObjective(0, 0), plan);
    }
}
