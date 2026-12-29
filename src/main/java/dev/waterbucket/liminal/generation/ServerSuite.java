package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;
import java.util.Random;

/** Row coordinates are shared by the cooling plenum, cable ladder and rack installers. */
record ServerSuite(FloorPlan.Room room, int chaseSide, int stagger, boolean repaired) implements RoomAssembly {
    static ServerSuite plan(FloorPlan floor, FloorPlan.Room room) {
        long key = floor.seed() ^ ((long) floor.depth() << 32) ^ room.id();
        var shape = new Random(key * 0x9e3779b97f4a7c15L);
        return new ServerSuite(room, shape.nextBoolean() ? 1 : -1, shape.nextInt(2),
                new Random(key * 0x632be59bd9b4e019L).nextInt(4) == 0);
    }

    DispatchStation pressurizationStation(long seed) {
        // The three clear positions in the recessed plenum share its rear service wall.
        int offset = Math.floorMod(seed ^ room.id(), 3);
        return new DispatchStation("prime", room.x() - chaseSide * offset, room.z() - 6, Facing.SOUTH);
    }

    private boolean rack(int dx, int dz) {
        int inset = dz == 0 ? stagger * chaseSide : 0;
        return Math.abs(dx - inset) >= 2 && Math.abs(dx) <= room.width()/2 - 2;
    }

    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        int half = room.width()/2;
        for (int dx = 1-half; dx < half; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                int x = room.x()+dx, z = room.z()+dz;
                boolean shaft = dx == chaseSide*(half-1) && Math.abs(dz) <= 3;
                boolean plenum = dz == -6 && (dx*chaseSide > 0 || dx*chaseSide < -2);
                boolean intake = dz == -4 || dz == -1 || dz == 4;
                Surface floor = intake && rack(dx, dz == 4 ? 3 : dz+1) ? Surface.ACCESS_RETURN : Surface.ACCESS_PANEL;
                if (layers.contains(Layer.HISTORY) && repaired && dx == -chaseSide && dz == 4) floor = Surface.ACCESS_REPLACEMENT;
                if (layers.contains(Layer.MATERIALS)) layout.set(x, 0, z, floor);
                if (layers.contains(Layer.MATERIALS)) layout.set(x, 4, z, Surface.TECH_GRID);
                if (!layers.contains(Layer.ARCHITECTURE)) continue;
                // Continue the return plenum behind its recessed service position.
                if (dz == -6 && !plenum) {
                    for (int y = 1; y <= 3; y++) {
                        layout.set(x, y, z-1, y == 3 ? Surface.AIR_HANDLER : Surface.SERVICE_LINER);
                    }
                }
                if (shaft || plenum) {
                    for (int y = 1; y <= 3; y++) {
                        Surface skin = plenum && y == 2 ? Surface.AIR_HANDLER : Surface.SERVICE_LINER;
                        if (shaft && dz % 3 == 0) skin = Surface.PATCH_RISER;
                        layout.set(x, y, z, skin);
                    }
                }
            }
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        boolean furnished = layers.contains(Layer.FURNISHING);
        boolean services = layers.contains(Layer.INFRASTRUCTURE);
        int half = room.width()/2;
        for (int dz : new int[]{-3, 0, 3}) {
            for (int dx = 1-half; dx < half; dx++) {
                if (dx == chaseSide*(half-1)) continue;
                int x = room.x()+dx, z = room.z()+dz;
                boolean populated = furnished && rack(dx, dz);
                if (populated) OfficeFixtures.stack(fixtures, "switch", x, z, dz == 3 ? Facing.SOUTH : Facing.NORTH);
                if (services) fixtures.add(new OfficeFixtures(populated ? "data_drop" : "data_bridge", x, 3, z, Facing.NORTH));
            }
        }
    }
}
