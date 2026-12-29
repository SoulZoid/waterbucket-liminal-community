package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;

/** Building services share the stores entrance. A cross aisle separates the bench and locker recess. */
record MaintenanceBay(FloorPlan.Room room, int riser, boolean repaired) implements RoomAssembly {
    static MaintenanceBay plan(FloorPlan floor, FloorPlan.Room room) {
        return new MaintenanceBay(room, room.z() - 1 + Math.floorMod(floor.seed(), 2),
                Math.floorMod(floor.seed(), 5) == 2);
    }

    DispatchStation isolation() {
        return new DispatchStation("isolate", room.right()-2, room.z()+3, Facing.NORTH);
    }

    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        int west = room.left()+1, east = room.right()-1;
        for (int z = room.north()+1; z < room.south(); z++) {
            for (int x = west; x <= east; x++) {
                if (layers.contains(Layer.MATERIALS)) {
                    boolean trench = x == east-1 && z >= riser-2 && z <= room.z()+4;
                    layout.set(x, 0, z, trench ? Surface.METAL_GRID : Surface.SWITCH_SLAB);
                    layout.set(x, 4, z, Surface.CONCRETE_CEILING);
                    if (repaired && layers.contains(Layer.HISTORY) && x == east-2 && Math.abs(z-riser) <= 1)
                        layout.set(x, 0, z, Surface.POLISHED_CONCRETE);
                }
                if (!layers.contains(Layer.ARCHITECTURE)) continue;
                for (int y = 1; y <= 3; y++) {
                    if (z == room.south()-1) layout.set(x, y, z+1, Surface.BLOCKWORK);
                    if (z < room.north()+3) continue;
                    // The return air cabinet backs the isolation station at the end of the trench.
                    if (x == east-1 && z == room.z()+4)
                        layout.set(x, y, z, y == 3 ? Surface.AIR_HANDLER : Surface.SWITCH_FRAME);
                    if (x == west || x == east) {
                        boolean pier = Math.abs(z-riser) == 2;
                        layout.set(x, y, z, pier ? Surface.SWITCH_FRAME :
                                y == 1 ? Surface.PAINTED_CONCRETE : Surface.BLOCKWORK);
                    }
                }
            }
        }
        if (layers.contains(Layer.INFRASTRUCTURE)) {
            // The unrotated clamp touches min X. Rotate 180 degrees to seat it on the east lining.
            for (int z = riser; z <= riser+1; z++)
                for (int y = 1; y <= 3; y++)
                    layout.set(east-1, y, z, Surface.VERTICAL_PIPE, Facing.SOUTH);
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        if (!layers.contains(Layer.FURNISHING)) return;
        int x = room.left()+2;
        OfficeFixtures.stack(fixtures, "basin", x, riser-1, Facing.EAST);
        for (int z = riser; z <= riser+1; z++)
            fixtures.add(new OfficeFixtures("counter", x, 1, z, Facing.EAST));
    }
}
