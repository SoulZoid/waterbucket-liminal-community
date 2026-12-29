package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.generation.FloorPlan.Room;

/** Block-model fixtures for categories absent from the current Meridian catalog. */
final class OfficeFitOut {
    private OfficeFitOut() {}

    static void fixtures(Blueprint layout, Room room, long seed) {
        int x = room.left() + 3;
        int z = room.north() + 3;
        int far = room.south() - 3;
        int right = room.right() - 3;
        boolean variant = ((seed >>> room.id()) & 1) == 0;
        switch (room.template()) {
            case RECEPTION -> {
                for (int i = 0; i < 4; i++) layout.set(x + i, 1, far, Surface.RECEPTION, Facing.SOUTH);
                for (int i = 0; i < 3; i++) layout.set(right, 1, z + i * 2, Surface.LOUNGE_CHAIR, Facing.WEST);
                layout.set(right - 2, 1, z + 2, Surface.SIDE_TABLE);
            }
            case CONFERENCE -> {
                int center = room.z() + (variant ? 1 : -1);
                int half = variant ? 3 : 2;
                for (int i = -half; i <= half; i++) {
                    layout.set(room.x() + i, 1, center, Surface.MEETING_TABLE);
                }
            }
            case BREAK_ROOM -> {
                for (int i = 0; i < 4; i++) layout.set(x + i, 1, z, Surface.SIDE_TABLE);
                layout.set(x + 4, 1, z, Surface.WATER_COOLER);
                layout.set(right, 1, z + 2, Surface.LOUNGE_CHAIR, Facing.WEST);
                layout.set(right - 2, 1, z + 2, Surface.SIDE_TABLE);
            }
            case PRINT_ROOM -> {
                layout.set(x, 1, z, Surface.COPIER);
                layout.set(x + 1, 1, z, Surface.SHELF);
            }
            case STORAGE -> {
                for (int px = x - 1; px <= right + 1; px++) layout.set(px, 1, far, Surface.SHELF, Facing.SOUTH);
            }
            case SERVER_ROOM, ELECTRICAL -> {
                int count = variant ? 3 : 4;
                for (int i = 0; i < count; i++) {
                    layout.set(x + i, 1, z, Surface.WALL_PANEL);
                    layout.set(x + i, 2, z, Surface.WALL_PANEL);
                    layout.set(x + i, 3, z, Surface.CONDUIT);
                }
            }
            case RESTROOM -> {
                // Stall partitions establish the room program while plumbing assets are pending.
                for (int px = x; px <= right; px += 3) {
                    layout.fill(px, 1, z, px, 2, z + 2, Surface.PARTITION);
                }
                for (int px = x; px <= right; px++) layout.set(px, 0, z + 4, Surface.CERAMIC_FLOOR);
            }
            default -> { }
        }
    }
}
