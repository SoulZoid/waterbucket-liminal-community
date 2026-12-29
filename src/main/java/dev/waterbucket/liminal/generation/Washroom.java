package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;

/** A common wet wall behind the pans, fixed cubicles and a perpendicular vanity run. */
record Washroom(FloorPlan.Room room, Facing aisle, int step, int back, int first, int last,
                boolean renewed) implements RoomAssembly {
    static Washroom plan(FloorPlan floor, FloorPlan.Room room) {
        Facing aisle = floor.architecture().primary(room.id()).outward();
        int step = aisle == Facing.SOUTH ? 1 : -1;
        int back = step > 0 ? room.north()+2 : room.south()-2;
        boolean wide = room.width() >= 15;
        return new Washroom(room, aisle, step, back, wide ? -4 : -3, wide ? 5 : 3,
                Math.floorMod(floor.seed(), 4) == 0);
    }

    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        for (int x = room.left()+1; x < room.right(); x++) {
            for (int z = room.north()+1; z < room.south(); z++) {
                boolean chase = z == back-step;
                boolean sinks = x == room.right()-1 && z >= room.z()-1 && z <= room.z()+2;
                if (layers.contains(Layer.MATERIALS))
                    layout.set(x, 4, z, Surface.PLASTER_CEILING);
                if (layers.contains(Layer.ARCHITECTURE) && (chase || sinks)) {
                    layout.set(x, 1, z, Surface.CERAMIC_WALL);
                    layout.set(x, 2, z, Surface.CERAMIC_WALL);
                    layout.set(x, 3, z, Surface.OFFICE_PAINT);
                    if (layers.contains(Layer.HISTORY) && renewed && sinks)
                        layout.set(x, 3, z, Surface.CERAMIC_WALL);
                }
            }
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        int x = room.x();
        if (layers.contains(Layer.FURNISHING)) {
            for (int stall = first+1; stall < last; stall += 3)
                fixtures.add(new OfficeFixtures("wc_pan", x + stall, 1, back, aisle));
            for (int sink = 0; sink < 3; sink++)
                OfficeFixtures.stack(fixtures, "basin", room.right()-2, room.z()+step*sink, Facing.WEST);
        }
        if (!layers.contains(Layer.ARCHITECTURE)) return;
        for (int side = first; side <= last; side += 3) {
            for (int dz = 0; dz < 3; dz++)
                OfficeFixtures.stack(fixtures, "partition", x+side, back+step*dz, aisle);
            if (side < last) OfficeFixtures.stack(fixtures, "partition", x+side+1, back+2*step, Facing.EAST);
        }
    }
}
