package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;

/** Two backed banks, a transverse high-level bus and a wall run to the existing breaker. */
record SwitchRoom(FloorPlan.Room room, int left, int right, boolean renewed) implements RoomAssembly {
    static SwitchRoom plan(FloorPlan floor, FloorPlan.Room room) {
        int offset = room.width() >= 13 ? (int) (floor.seed() & 1) : 0;
        return new SwitchRoom(room, -2-offset, 3, Math.floorMod(floor.seed(), 5) == 1);
    }

    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        int half = room.width()/2;
        for (int dx = 1-half; dx < half; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                int x = room.x()+dx, z = room.z()+dz;
                boolean bank = dz >= -4 && dz <= 4;
                boolean chase = dx < left || dx > right;
                boolean pier = Math.abs(dx) == half-1 && !bank;
                // Step back the masonry at the service end. Do not expose a walkable void.
                boolean solid = chase && (bank || pier || (dz < 0 && (dx < left-1 || dx > right+1)));
                boolean mat = bank && (dx == left+1 || dx == right-1);
                if (layers.contains(Layer.MATERIALS)) {
                    layout.set(x, 0, z, mat ? Surface.SWITCH_MAT : Surface.SWITCH_SLAB);
                    layout.set(x, 4, z, Surface.SWITCH_DECK);
                }
                if (!layers.contains(Layer.ARCHITECTURE)) continue;
                for (int y = 1; y <= 3; y++) {
                    if (dz == -6 && dx <= -1) layout.set(x, y, z, Surface.BLOCKWORK);
                    if (dz == -6) layout.set(x, y, z-1, Surface.BLOCKWORK);
                    if (solid) layout.set(x, y, z, bank && Math.abs(dz)==4 ? Surface.SWITCH_FRAME : Surface.BLOCKWORK);
                    if (dz == -6 && dx == 2) layout.set(x, y, z-1, Surface.SWITCH_FRAME);
                }
                if (layers.contains(Layer.HISTORY) && renewed && dx == 2 && dz == -5) layout.set(x, 0, z, Surface.POLISHED_CONCRETE);
            }
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        boolean furnished = layers.contains(Layer.FURNISHING);
        boolean services = layers.contains(Layer.INFRASTRUCTURE);
        for (int bank : new int[]{left, right}) {
            Facing face = bank == left ? Facing.EAST : Facing.WEST;
            for (int dz = -4; dz <= 4; dz++) {
                if (furnished) OfficeFixtures.stack(fixtures, "distribution", room.x()+bank, room.z()+dz, face);
                if (services) {
                    String tap = dz == 4 ? (furnished ? "bus_end" : "bus_cap")
                            : (furnished ? "bus_tap" : "bus_blank");
                    add(fixtures, tap, bank, 3, dz);
                }
            }
        }
        if (furnished) OfficeFixtures.stack(fixtures, "transformer", room.x()-1, room.z()-5, Facing.SOUTH);
        if (!services) return;
        for (int dx = left; dx <= right; dx++) {
            String model = dx == left ? "bus_left" : dx == right ? "bus_right" : dx == 2 ? "bus_tee" : dx == -1 && furnished ? "bus_branch" : "bus_straight";
            add(fixtures, model, dx, 3, -5);
        }
        add(fixtures, "bus_bend", 2, 3, -6);
        add(fixtures, "bus_feed", 2, 2, -6);
    }

    private void add(List<OfficeFixtures> fixtures, String model, int dx, int y, int dz) {
        fixtures.add(new OfficeFixtures(model, room.x()+dx, y, room.z()+dz, Facing.NORTH));
    }
}
