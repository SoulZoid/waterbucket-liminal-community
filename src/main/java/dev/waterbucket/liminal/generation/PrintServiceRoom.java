package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;

/** The copier bank sits on a washable service deck beside an enclosed overhead return. */
record PrintServiceRoom(FloorPlan.Room room) implements RoomAssembly {
    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        int equipmentEdge = room.right() - 1;
        int centre = room.x();
        int rear = room.north() + 1;
        int entry = room.south() - 1;
        for (int z = rear; z <= entry; z++) {
            if (layers.contains(Layer.MATERIALS)) {
                // Keep the resilient cart lane continuous from the public doorway.
                layout.fill(centre + 1, 0, z, equipmentEdge, 0, z, Surface.LINOLEUM);
                layout.set(equipmentEdge, 0, z, Surface.POLISHED_CONCRETE);
                layout.set(room.right(), 1, z, Surface.PAINTED_CONCRETE);
            }
            if (layers.contains(Layer.ARCHITECTURE)) {
                layout.set(equipmentEdge, 3, z, Surface.CONCRETE_CEILING);
                if (z < room.z()) {
                    layout.set(room.right(), 2, z, Surface.BLOCKWORK);
                    layout.set(room.right(), 3, z, Surface.BLOCKWORK);
                }
            }
        }
        if (layers.contains(Layer.INFRASTRUCTURE)) {
            for (int z = room.z() - 2; z <= room.z() + 1; z++) {
                layout.set(equipmentEdge, 3, z, Surface.AIR_HANDLER, Facing.WEST);
            }
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        // The existing collation desk and cabinets furnish the equipment side.
    }
}
