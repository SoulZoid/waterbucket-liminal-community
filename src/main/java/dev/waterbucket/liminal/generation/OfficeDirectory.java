package dev.waterbucket.liminal.generation;

import java.util.ArrayList;
import java.util.List;

/** Meridian enamel plates and orientation maps. Both map readers face south. */
public record OfficeDirectory(String model, int x, int z, Facing facing) {
    public static List<OfficeDirectory> layout(FloorPlan floor) {
        var signs = new ArrayList<OfficeDirectory>();
        String index = "index_" + eastOf(floor, RoomTemplate.OPEN_OFFICE, RoomTemplate.SERVER_ROOM)
                + eastOf(floor, RoomTemplate.RECEPTION, RoomTemplate.ELEVATOR_LOBBY);
        for (var room : floor.rooms()) {
            String label = switch (room.template()) {
                case PRINT_ROOM -> "print";
                case CONFERENCE -> "conference";
                case ELECTRICAL -> "electrical";
                case ELEVATOR_LOBBY -> "freight";
                case RECEPTION -> "reception";
                case OPEN_OFFICE -> "operations";
                case EXECUTIVE_OFFICE -> "executive";
                case BREAK_ROOM -> "break";
                case SERVER_ROOM -> "server";
                case RESTROOM -> "wc";
                default -> null;
            };
            if (label == null) continue;
            var door = floor.architecture().primary(room.id());
            int z = door.z() + (door.outward() == Facing.NORTH ? -1 : 1);
            signs.add(new OfficeDirectory("plate_" + label, door.x() + 3, z, door.outward()));
            if (room.template() == RoomTemplate.RECEPTION || room.template() == RoomTemplate.ELEVATOR_LOBBY) {
                signs.add(new OfficeDirectory(index, door.x() - 2, z, door.outward()));
            }
        }
        var lift = LiftLayout.at(floor, floor.exit());
        signs.add(new OfficeDirectory("service_card", lift.x() - 6, lift.z() - 1, Facing.NORTH));
        return List.copyOf(signs);
    }

    private static int eastOf(FloorPlan floor, RoomTemplate a, RoomTemplate b) {
        return center(floor, a) > center(floor, b) ? 1 : 0;
    }

    private static int center(FloorPlan floor, RoomTemplate use) {
        return floor.rooms().stream().filter(r -> r.template() == use).findFirst().orElseThrow().x();
    }
}
