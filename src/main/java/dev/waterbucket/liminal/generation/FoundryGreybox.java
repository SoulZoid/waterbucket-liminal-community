package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.corruption.Corruption;
import java.util.List;

/** Shared freight adapter for development-only architectural studies. */
public final class FoundryGreybox {
    public static final List<String> IDS = List.of("env_002", "env_003");

    private FoundryGreybox() {}

    public static boolean enabled() {
        return Boolean.getBoolean("waterbucket_liminal.foundry");
    }

    public static boolean supports(String id) {
        return id != null && IDS.contains(id);
    }

    public static FloorPlan plan(long seed, int depth) {
        var effects = new Corruption.RoomEffects(false, false, false, false, false, false, false, false);
        var lobby = new FloorPlan.Room(0, 16, 16, 17, 17, 6, RoomTemplate.ELEVATOR_LOBBY,
                effects, Anomaly.NONE, VisualStage.OCCUPIED);
        var architecture = new OfficeArchitecture(List.of(), List.of(), false, false, true, false, true, 0);
        return new FloorPlan(seed, depth, Theme.OFFICE, List.of(lobby), List.of(), 0, 0,
                new OfficeObjective(0, 0), architecture);
    }

    public static OfficeObjective.Point returnPanel(FloorPlan floor) {
        var travel = floor.objective().landingControl(floor, OfficeObjective.Control.TRAVEL);
        return new OfficeObjective.Point(travel.x(), travel.y() + 1, travel.z());
    }

    public static Blueprint blueprint(String id, FloorPlan floor) {
        var blueprint = Blueprint.of(floor);
        blueprint.fill(23, 1, 12, 24, 3, 16, Surface.AIR);
        var panel = returnPanel(floor);
        blueprint.set(panel.x(), panel.y(), panel.z(), Surface.LIFT_PANEL);
        switch (id) {
            case "env_002" -> FoundryPoolrooms.paint(blueprint, floor.seed());
            case "env_003" -> FoundryParking.paint(blueprint, floor.seed());
            default -> throw new IllegalArgumentException("Unknown greybox " + id);
        }
        return blueprint;
    }
}
