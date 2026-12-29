package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;

/** A recessed presentation wall with two acoustic side returns and a ceiling pocket for the screen. */
public record MeetingRoom(FloorPlan.Room room, int tableZ, boolean filed, boolean refitted) implements RoomAssembly {
    public static MeetingRoom plan(FloorPlan floor, FloorPlan.Room room) {
        int tableZ = room.z() + (floor.architecture().conference() ? 1 : 4);
        return new MeetingRoom(room, tableZ, (floor.seed() & 1) == 0, Math.floorMod(floor.seed(), 5) == 0);
    }

    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        int rear = room.south()-1;
        for (int x = room.left()+1; x < room.right(); x++) {
            int off = Math.abs(x-room.x());
            for (int z = room.north()+1; z <= rear; z++) {
                boolean edge = off >= 6 || z <= room.north()+2 || z >= rear-1;
                if (layers.contains(Layer.MATERIALS)) {
                    layout.set(x, 0, z, z >= rear-1 ? Surface.HARDWOOD : Surface.OFFICE_CARPET);
                    layout.set(x, 4, z, edge ? Surface.PLASTER_CEILING : Surface.CEILING_TILE);
                }
                if (!layers.contains(Layer.ARCHITECTURE)) continue;
                boolean pilaster = off == 6 && (z == room.z()-2 || z == room.z()+3);
                if (z == rear || (off >= 4 && z == rear-1) || pilaster) {
                    for (int y = 1; y <= 3; y++)
                        layout.set(x, y, z, off <= 2 ? Surface.OFFICE_PAINT : Surface.VENEER);
                } else if (off <= 3 && z == rear-1) {
                    layout.set(x, 3, z, Surface.TRIM);
                }
                if (layers.contains(Layer.HISTORY) && refitted && pilaster)
                    layout.set(x, 1, z, Surface.TRIM);
            }
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        int x = room.x();
        if (layers.contains(Layer.FURNISHING)) {
            for (int dx = -3; dx < 3; dx++) {
                String piece = dx == -3 || dx == 2 ? "table_end" : "table_span";
                fixtures.add(new OfficeFixtures(filed && dx == -1 ? "minutes" : piece, x+dx, 1, tableZ, Facing.NORTH));
                fixtures.add(new OfficeFixtures(!filed && dx == 1 ? "minutes" : piece, x+dx, 1, tableZ+1, Facing.SOUTH));
            }
        }
        if (!layers.contains(Layer.INFRASTRUCTURE)) return;
        for (int dx = -2; dx <= 2; dx++) {
            fixtures.add(new OfficeFixtures("counter", x+dx, 1, room.south()-2, Facing.NORTH));
            fixtures.add(new OfficeFixtures("projection", x+dx, 2, room.south()-2, Facing.NORTH));
        }
    }
}
