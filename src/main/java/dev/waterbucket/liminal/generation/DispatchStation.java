package dev.waterbucket.liminal.generation;

import java.util.List;

/** Dispatch controls are mounted on their equipment or its service wall. */
public record DispatchStation(String id, int x, int z, Facing facing) {
    public static List<DispatchStation> layout(FloorPlan floor) {
        var lift = LiftLayout.at(floor, floor.exit());
        return List.of(hall(floor, RoomTemplate.PRINT_ROOM, "manifest"),
                hall(floor, RoomTemplate.EXECUTIVE_OFFICE, "endorse"),
                hall(floor, RoomTemplate.STORAGE, "isolate"),
                hall(floor, RoomTemplate.SERVER_ROOM, "prime"),
                new DispatchStation("priority", lift.x() + 4, lift.z() - 1, Facing.NORTH),
                new DispatchStation("service", lift.x() + 3, lift.z() - 1, Facing.NORTH));
    }

    private static DispatchStation hall(FloorPlan floor, RoomTemplate template, String id) {
        var room = floor.rooms().stream().filter(r -> r.template() == template).findFirst().orElseThrow();
        if (template == RoomTemplate.STORAGE && floor.architecture().maintenance())
            return MaintenanceBay.plan(floor, room).isolation();
        if (template == RoomTemplate.SERVER_ROOM && floor.architecture().revision() >= OfficeArchitecture.PRINT_SERVICES_VERSION)
            return ServerSuite.plan(floor, room).pressurizationStation(floor.seed());
        var door = floor.architecture().primary(room.id());
        int x = door.x() - 2;
        if (x <= room.left()) x = door.x() + 3;
        return new DispatchStation(id, x, door.z() + (door.outward() == Facing.NORTH ? -1 : 1), door.outward());
    }
}
