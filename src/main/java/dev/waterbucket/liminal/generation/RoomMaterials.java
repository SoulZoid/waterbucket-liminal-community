package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.generation.FloorPlan.Room;

record RoomMaterials(Surface wall, Surface floor, Surface ceiling) {
    static RoomMaterials choose(Room room, boolean hotel) {
        int pick = room.id();
        VisualStage palette = room.effects().materialShift() ? room.stage() : VisualStage.OCCUPIED;
        return switch (palette) {
            case OCCUPIED -> new RoomMaterials(
                    hotel ? pick % 3 == 0 ? Surface.HOTEL_PLASTER : Surface.HOTEL_WALLPAPER
                          : pick % 4 == 0 ? Surface.OFFICE_PANEL : Surface.DRYWALL,
                    hotel ? pick % 4 == 0 ? Surface.HARDWOOD : Surface.HOTEL_CARPET
                          : pick % 5 == 0 ? Surface.LINOLEUM : Surface.OFFICE_CARPET,
                    hotel ? Surface.PLASTER_CEILING : Surface.CEILING_TILE);
            case NEGLECTED -> new RoomMaterials(
                    pick % 3 == 0 ? Surface.DAMP_WALL : Surface.AGED_WALLPAPER,
                    hotel ? Surface.HOTEL_CARPET : Surface.OFFICE_CARPET,
                    Surface.CEILING_TILE);
            case SERVICE -> new RoomMaterials(
                    pick % 3 == 0 ? Surface.CERAMIC_WALL : pick % 3 == 1 ? Surface.PAINTED_CONCRETE : Surface.PEELING_PAINT,
                    pick % 3 == 0 ? Surface.CERAMIC_FLOOR : pick % 3 == 1 ? Surface.VINYL : Surface.RUBBER,
                    pick % 2 == 0 ? Surface.METAL_GRID : Surface.CONCRETE_CEILING);
            case INVERTED -> new RoomMaterials(
                    pick % 3 == 0 ? Surface.INDUSTRIAL_STEEL : pick % 3 == 1 ? Surface.HOTEL_WALLPAPER : Surface.VOID_PANEL,
                    pick % 3 == 0 ? Surface.HOTEL_CARPET : pick % 3 == 1 ? Surface.POLISHED_CONCRETE : Surface.HARDWOOD,
                    pick % 2 == 0 ? Surface.METAL_GRID : Surface.STAINED_CEILING);
        };
    }
}
