package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OfficeObjectiveTest {
    @Test
    void bothElectricalLayoutsKeepEveryRoomConnectedToTheBreakerAndLift() {
        var architect = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);
        var electricalLocations = new HashSet<Integer>();
        for (int seed = 0; seed < 24; seed++) {
            for (int depth : new int[]{0, 3, 7}) {
                FloorPlan floor = architect.office(seed, depth, null, null);
                var objective = floor.objective();
                var blueprint = Blueprint.of(floor);
                var previous = Blueprint.of(floor, false);
                electricalLocations.add(objective.electrical());
                for (var room : floor.rooms()) {
                    assertEquals(NativeRoom.Family.OFFICE, NativeRoom.from(floor, room).family());
                    objective.direction(floor, room.id(), objective.electrical());
                    objective.direction(floor, room.id(), floor.exit());
                    if (room.template() == RoomTemplate.CONFERENCE) {
                        assertEquals(Surface.OFFICE_CHAIR, blueprint.get(room.x() + 3, 1, room.z() + 4));
                        assertEquals(Surface.OFFICE_CHAIR, blueprint.get(room.x() + 5, 1, room.z() + 4));
                    } else if (room.template() == RoomTemplate.SERVICE_HALL) {
                        assertEquals(Surface.SHELF, blueprint.get(room.x() - 3, 1, room.z() + 4));
                    }
                    for (int offset = -2; offset <= 2; offset++) {
                        for (int dx = -5; dx <= 5; dx++) {
                            assertEquals(previous.get(room.x() + dx, 1, room.z() + offset),
                                    blueprint.get(room.x() + dx, 1, room.z() + offset), "East-west aisle");
                            assertEquals(previous.get(room.x() + offset, 1, room.z() + dx),
                                    blueprint.get(room.x() + offset, 1, room.z() + dx), "North-south aisle");
                        }
                    }
                }
                var reception = floor.rooms().get(floor.entry());
                for (int dx = 4; dx <= 5; dx++) {
                    for (int dz = 0; dz <= 6; dz++) {
                        assertEquals(previous.get(reception.x() + dx, 1, reception.z() + dz),
                                blueprint.get(reception.x() + dx, 1, reception.z() + dz), "Arrival lift clearance");
                    }
                }
                for (var control : OfficeObjective.Control.values()) {
                    var p = objective.control(floor, control);
                    assertEquals(Surface.OFFICE_CONTROL, blueprint.get(p.x(), p.y(), p.z()));
                }
                for (var point : objective.doors(floor)) {
                    assertEquals(Surface.INDUSTRIAL_STEEL, blueprint.get(point.x(), point.y(), point.z()));
                }
                assertTrue(blueprint.occupied().stream().noneMatch(voxel -> voxel.surface() == Surface.DEPARTURE));
            }
        }
        assertEquals(2, electricalLocations.size());
    }
}
