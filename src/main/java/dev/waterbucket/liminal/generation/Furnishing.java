package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.generation.FloorPlan.Room;

/** Coordinated prop groups reuse the same directional model blocks. */
final class Furnishing {
    private Furnishing() {}

    static void refineOffice(Blueprint layout, Room room, long seed) {
        int x = room.x();
        int z = room.z();
        switch (room.template()) {
            case OPEN_OFFICE -> {
                // Workstations face a shared partition. The two center aisles stay open.
                for (int side : new int[]{-1, 1}) {
                    int deskZ = z + 4 * side;
                    for (int dx = -6; dx <= 6; dx += 3) {
                        if (dx == 0) continue;
                        Facing front = side < 0 ? Facing.NORTH : Facing.SOUTH;
                        Surface desktop = ((seed ^ room.id() ^ dx ^ side) & 1) == 0
                                ? Surface.DESK_PAPERS : Surface.DESK_TERMINAL;
                        flank(layout, x + dx, deskZ, desktop, front);
                        flank(layout, x + dx, deskZ + side, Surface.OFFICE_CHAIR, front);
                        flank(layout, x + dx, deskZ - side, Surface.CUBICLE, front);
                        flank(layout, x + dx + Integer.signum(dx), deskZ - side, Surface.CUBICLE, front);
                    }
                }
            }
            case RECEPTION -> {
                for (int dx = -6; dx <= -3; dx++) {
                    flank(layout, x + dx, z - 4, Surface.RECEPTION, Facing.SOUTH);
                }
                flank(layout, x - 6, z - 3, Surface.RECEPTION, Facing.WEST);
                flank(layout, x - 4, z - 3, Surface.OFFICE_CHAIR, Facing.NORTH);
                flank(layout, x + 5, z - 4, Surface.LOUNGE_CHAIR, Facing.WEST);
                flank(layout, x + 6, z - 4, Surface.SIDE_TABLE, Facing.WEST);
            }
            case CONFERENCE -> {
                for (int dx = 3; dx <= 6; dx++) {
                    flank(layout, x + dx, z + 3, Surface.MEETING_TABLE, Facing.NORTH);
                    if (dx % 2 != 0) {
                        flank(layout, x + dx, z + 4, Surface.OFFICE_CHAIR, Facing.NORTH);
                    }
                }
            }
            case SERVICE_HALL -> {
                for (int dz = 3; dz <= 5; dz++) {
                    flank(layout, x - 3, z + dz, Surface.SHELF, Facing.WEST);
                }
                flank(layout, x + 3, z - 4, Surface.CLEANING_CART, Facing.WEST);
            }
            default -> { }
        }
    }

    private static void flank(Blueprint layout, int x, int z, Surface prop, Facing facing) {
        Surface backing = layout.get(x, 1, z);
        if ((backing == Surface.AIR || backing == Surface.BASEBOARD) && layout.get(x, 2, z) == Surface.AIR) {
            layout.set(x, 1, z, prop, facing);
        }
    }

    static void place(Blueprint blueprint, Room room, boolean hotel) {
        int x = room.left() + 2;
        int z = room.north() + 2;
        int rx = room.right() - 2;
        int sz = room.south() - 2;
        boolean workroom = room.template() == RoomTemplate.ARRIVAL && !hotel;
        if (workroom || room.template() == RoomTemplate.OPEN_OFFICE) {
            blueprint.set(x, 1, z, Surface.DESK_TERMINAL);
            blueprint.set(x + 1, 1, z, Surface.DESK_PAPERS);
            blueprint.set(x + 1, 1, z + 1, Surface.OFFICE_CHAIR,
                    room.effects().displacedFurniture() ? Facing.EAST : Facing.NORTH);
            blueprint.set(x - 1, 1, z + 1, Surface.WASTEBASKET);
            if (!workroom) {
                blueprint.set(rx, 1, sz, Surface.DESK_TERMINAL, Facing.SOUTH);
                blueprint.set(rx, 1, sz - 1, Surface.OFFICE_CHAIR, Facing.SOUTH);
                blueprint.set(rx - 2, 1, z + 1, Surface.CUBICLE, Facing.EAST);
                blueprint.set(rx - 2, 1, z + 2, Surface.CUBICLE, Facing.EAST);
                blueprint.set(rx - 2, 2, z + 1, Surface.GLASS_PARTITION, Facing.EAST);
                blueprint.set(rx - 2, 2, z + 2, Surface.GLASS_PARTITION, Facing.EAST);
                blueprint.set(rx, 1, z + 1, Surface.DESK_PAPERS, Facing.EAST);
                blueprint.set(rx - 1, 1, z + 1, Surface.OFFICE_CHAIR, Facing.EAST);
            } else {
                blueprint.set(rx, 1, sz, Surface.WATER_COOLER, Facing.SOUTH);
            }
            return;
        }
        switch (room.template()) {
            case RECEPTION -> {
                for (int i = 0; i < 3; i++) blueprint.set(x + i, 1, z, Surface.RECEPTION);
                blueprint.set(x + 1, 1, z + 1, Surface.OFFICE_CHAIR);
                blueprint.set(rx, 1, sz, Surface.WATER_COOLER, Facing.SOUTH);
            }
            case PRIVATE_OFFICES -> {
                blueprint.set(x, 1, z, Surface.DESK_TERMINAL);
                blueprint.set(x, 1, z + 1, Surface.OFFICE_CHAIR);
                blueprint.set(rx, 1, sz, Surface.DESK_PAPERS, Facing.SOUTH);
                blueprint.set(rx, 1, sz - 1, Surface.OFFICE_CHAIR, Facing.SOUTH);
            }
            case BREAK_ROOM -> {
                blueprint.set(x, 1, z, Surface.WATER_COOLER);
                blueprint.set(x + 2, 1, z, Surface.SIDE_TABLE);
                blueprint.set(x + 3, 1, z, Surface.SIDE_TABLE);
                blueprint.set(rx, 1, sz, Surface.LOUNGE_CHAIR, Facing.SOUTH);
            }
            case SECURITY -> {
                blueprint.set(x, 1, z, Surface.DESK_TERMINAL);
                blueprint.set(x, 2, z, Surface.CRT);
                blueprint.set(x + 1, 1, z, Surface.DESK_TERMINAL);
                blueprint.set(x + 1, 2, z, Surface.CRT);
                blueprint.set(rx, 2, sz, Surface.CAMERA, Facing.SOUTH);
            }
            case SERVER_ROOM, ELECTRICAL -> {
                Surface equipment = room.template() == RoomTemplate.ELECTRICAL ? Surface.WALL_PANEL : Surface.INDUSTRIAL_STEEL;
                for (int i = 0; i < 3; i++) {
                    blueprint.set(x + i, 1, z, equipment);
                    blueprint.set(x + i, 2, z, equipment);
                    blueprint.set(x + i, 3, z, Surface.CONDUIT);
                }
                blueprint.set(rx, 1, sz, Surface.WALL_PANEL, Facing.SOUTH);
            }
            case ELEVATOR_LOBBY -> blueprint.set(room.x() + 4, 2, room.z() + 1, Surface.EXIT_SIGN, Facing.SOUTH);
            case RECORDS -> {
                for (int i = 0; i < 3; i++) blueprint.set(x + i, 1, z, Surface.FILING_CABINET);
                blueprint.set(rx, 1, sz, Surface.SHELF, Facing.SOUTH);
                blueprint.set(rx, 2, sz, Surface.CRT, Facing.SOUTH);
                blueprint.set(rx - 1, 1, sz, Surface.COPIER, Facing.SOUTH);
            }
            case CONFERENCE -> {
                for (int i = 0; i < 3; i++) blueprint.set(x + i, 1, z, Surface.MEETING_TABLE);
                blueprint.set(x, 1, z + 1, Surface.OFFICE_CHAIR);
                blueprint.set(x + 2, 1, z + 1, Surface.OFFICE_CHAIR);
                blueprint.set(x + 1, 1, z - 1, Surface.OFFICE_CHAIR, Facing.SOUTH);
                blueprint.set(rx, 1, sz, Surface.GLASS_PARTITION, Facing.EAST);
            }
            case GUEST_ROOM -> {
                blueprint.set(x, 1, z, Surface.BED_HEAD);
                blueprint.set(x, 1, z + 1, Surface.BED_FOOT);
                blueprint.set(x + 1, 1, z, Surface.SIDE_TABLE);
                blueprint.set(x, 2, room.north() + 1, Surface.CURTAIN);
                blueprint.set(rx, 1, sz, Surface.DRESSER, Facing.SOUTH);
                blueprint.set(rx, 2, room.south() - 1, Surface.MIRROR, Facing.SOUTH);
            }
            case HOTEL_LOBBY, GUEST_LOUNGE, ARRIVAL -> {
                blueprint.set(x, 1, z + 1, Surface.LOUNGE_CHAIR, Facing.WEST);
                blueprint.set(x + 1, 1, z + 1, Surface.SIDE_TABLE, Facing.SOUTH);
                blueprint.set(x, 1, z, Surface.SOFA_END_RIGHT, Facing.SOUTH);
                blueprint.set(x + 1, 1, z, Surface.SOFA_MIDDLE, Facing.SOUTH);
                blueprint.set(x + 2, 1, z, Surface.SOFA_END, Facing.SOUTH);
                blueprint.set(rx, 1, sz, Surface.LAMP_STAND);
                blueprint.set(rx, 2, sz, Surface.LAMP_SHADE);
                if (room.template() == RoomTemplate.HOTEL_LOBBY) {
                    for (int y = 1; y < room.height(); y++) blueprint.set(rx, y, z, Surface.COLUMN);
                    blueprint.set(rx - 1, 1, z, Surface.LUGGAGE_CART);
                    if (room.stage() == VisualStage.SERVICE) {
                        blueprint.set(rx - 2, 1, sz - 1, Surface.CLEANING_CART, Facing.WEST);
                        blueprint.set(rx - 3, 1, sz - 1, Surface.DRESSER, Facing.WEST);
                    }
                }
            }
            case LAUNDRY, SERVICE_HALL -> {
                blueprint.set(x, 1, z, Surface.CLEANING_CART);
                blueprint.set(x + 1, 1, z, Surface.SHELF);
            }
            case DEPARTURE -> blueprint.set(rx, 2, room.south() - 1, Surface.EXIT_SIGN, Facing.SOUTH);
            default -> { }
        }
    }
}
