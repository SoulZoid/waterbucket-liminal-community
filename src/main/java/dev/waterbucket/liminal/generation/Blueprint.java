package dev.waterbucket.liminal.generation;

import dev.waterbucket.liminal.generation.FloorPlan.Passage;
import dev.waterbucket.liminal.generation.FloorPlan.Room;
import java.util.ArrayList;
import java.util.List;

/** Rasterizes room shells, corridor shells, and local features without loading Minecraft. */
public final class Blueprint {
    private static final Surface[] SURFACES = Surface.values();
    private static final Facing[] FACES = Facing.values();
    private final short[] blocks = new short[Architect.X_SIZE * Architect.Z_SIZE * Architect.HEIGHT];

    public static Blueprint of(FloorPlan plan) {
        return of(plan, true);
    }

    public static Blueprint of(FloorPlan plan, boolean furnishedOffice) {
        return of(plan, furnishedOffice, RoomAssembly.COMPLETE);
    }

    public static Blueprint of(FloorPlan plan, boolean furnishedOffice, java.util.Set<RoomAssembly.Layer> layers) {
        Blueprint blueprint = new Blueprint();
        if (plan.architecture() != null) {
            blueprint.commercialOffice(plan, layers);
            return blueprint;
        }
        blueprint.corridors(plan);
        for (Room room : plan.rooms()) {
            var nativeRoom = NativeRoom.from(plan, room);
            blueprint.room(plan, room, nativeRoom.family() == NativeRoom.Family.OFFICE);
            nativeRoom.build(blueprint);
        }
        for (Passage passage : plan.passages()) {
            blueprint.openPorts(plan, passage);
        }
        Room entry = plan.rooms().get(plan.entry());
        Room exit = plan.rooms().get(plan.exit());
        blueprint.set(entry.x(), 0, entry.z(), Surface.ARRIVAL);
        if (plan.objective() == null) {
            blueprint.fill(exit.x() - 1, 0, exit.z() - 1, exit.x() + 1, 0, exit.z() + 1, Surface.DEPARTURE);
        } else {
            blueprint.installOfficeCircuit();
            plan.objective().build(blueprint, plan);
            if (furnishedOffice) {
                for (Room room : plan.rooms()) Furnishing.refineOffice(blueprint, room, plan.seed());
            }
        }
        return blueprint;
    }

    private void commercialOffice(FloorPlan plan, java.util.Set<RoomAssembly.Layer> layers) {
        boolean meridian = plan.architecture().meridian();
        paintCorridors(plan.architecture().paths(), false, false, !meridian);
        if (plan.architecture().serviceLoop()) ServiceCorridor.plan(plan).shell(this, layers);
        for (var room : plan.rooms()) {
            room(plan, room, true);
            if (room.template() == RoomTemplate.RESTROOM && plan.architecture().refinedVisuals())
                fill(room.left()+1, 0, room.north()+1, room.right()-1, 0, room.south()-1, Surface.CERAMIC_FLOOR);
            if (!plan.architecture().refinedVisuals()) OfficeFitOut.fixtures(this, room, plan.seed());
        }
        if (plan.architecture().layered()) {
            for (var room : plan.rooms()) {
                var assembly = RoomAssembly.plan(plan, room);
                if (assembly != null) assembly.shell(this, layers);
            }
        }
        var halls = plan.architecture().halls();
        for (int index = 4; index < halls.size(); index++) {
            var hall = halls.get(index);
            int x = (hall.left() + hall.right()) / 2, z = hall.south() + 1;
            if (meridian) {
                fill(x - 1, 1, z - 1, x + 1, 1, z - 1, Surface.AIR);
            } else {
                set(x, 1, z, Surface.DOOR_LEAF, Facing.SOUTH);
                set(x, 2, z, Surface.DOOR_LEAF_UPPER, Facing.SOUTH);
            }
            // A solid backing separates the sealed emergency stair entrance from the void.
            fill(x, 0, z + 1, x, 3, z + 1, Surface.PAINTED_CONCRETE);
            set(x, 3, z - (meridian ? 2 : 1), Surface.EXIT_SIGN, Facing.SOUTH);
        }
        for (var port : plan.architecture().ports()) {
            clearDoorTrim(port.x(), port.z() + (port.outward() == Facing.NORTH ? 1 : -1),
                    port.x() + 1, port.z() + (port.outward() == Facing.NORTH ? 1 : -1));
            frameZ(port.x(), port.z());
            if (plan.architecture().fitted()) {
                int hallZ = port.z() + (port.outward() == Facing.NORTH ? -1 : 1);
                clearDoorTrim(port.x(), hallZ, port.x() + 1, hallZ);
                fill(port.x(), 0, port.z(), port.x() + 1, 0, port.z(), Surface.OFFICE_CARPET);
            }
            if (meridian && MeridianArchitecture.hasDoor(plan, port)) {
                fill(port.x(), 1, port.z(), port.x() + 1, 3, port.z(), Surface.AIR);
                if (plan.architecture().fitted()) {
                    // The fixed-open leaf projects past the wall plane into the threshold approach.
                    for (int x = port.x() - 1; x <= port.x() + 2; x++) {
                        for (int z = port.z() - 2; z <= port.z() + 2; z++) {
                            Surface trim = get(x, 1, z);
                            if (trim == Surface.BASEBOARD || trim == Surface.BASEBOARD_CORNER) set(x, 1, z, Surface.AIR);
                        }
                    }
                }
            }
        }
        if (meridian) {
            for (var window : MeridianArchitecture.windows(plan)) {
                fill(window.left(), 2, window.z(), window.left() + window.width() - 1, 3, window.z(), Surface.AIR);
            }
            for (var lamp : MeridianArchitecture.lamps(plan)) {
                set(lamp.x() + (lamp.turn() == 1 ? 1 : 0), lamp.ceiling() - 1,
                        lamp.z() + (lamp.turn() == 0 ? 1 : 0), Surface.OFFICE_LIGHT_SOURCE);
            }
        }
        Room entry = plan.rooms().get(plan.entry());
        set(entry.x(), 0, entry.z(), Surface.ARRIVAL);
        installOfficeCircuit();
        plan.objective().build(this, plan);
        if (plan.architecture().finishedOpenings()) {
            for (int i = 0; i < blocks.length; i++) {
                if (SURFACES[blocks[i] >>> 2] == Surface.DRYWALL) {
                    blocks[i] = (short) ((Surface.OFFICE_PAINT.ordinal() << 2) | (blocks[i] & 3));
                }
            }
        }
    }

    private void installOfficeCircuit() {
        for (int i = 0; i < blocks.length; i++) {
            Surface surface = SURFACES[blocks[i] >>> 2];
            if (surface == Surface.FLUORESCENT || surface == Surface.FLUORESCENT_COLD
                    || surface == Surface.FLUORESCENT_FAULT || surface == Surface.INDUSTRIAL_FIXTURE) {
                blocks[i] = (short) ((Surface.OFFICE_FIXTURE.ordinal() << 2) | (blocks[i] & 3));
            }
        }
    }

    public Surface get(int x, int y, int z) {
        return SURFACES[blocks[index(x, y, z)] >>> 2];
    }

    public List<Voxel> occupied() {
        List<Voxel> result = new ArrayList<>();
        for (int x = 0; x < Architect.X_SIZE; x++) {
            for (int z = 0; z < Architect.Z_SIZE; z++) {
                for (int y = 0; y < Architect.HEIGHT; y++) {
                    Surface surface = get(x, y, z);
                    if (surface != Surface.AIR) {
                        result.add(new Voxel(x, y, z, surface, FACES[blocks[index(x, y, z)] & 3]));
                    }
                }
            }
        }
        return result;
    }

    private void room(FloorPlan plan, Room room, boolean furnished) {
        boolean hotel = plan.theme() == Theme.HOTEL;
        boolean study = plan.architecture() != null && plan.architecture().fitted()
                && (room.template() == RoomTemplate.OPEN_OFFICE || room.template() == RoomTemplate.PRIVATE_OFFICES);
        var materials = study ? new RoomMaterials(Surface.DRYWALL, Surface.OFFICE_CARPET, Surface.CEILING_TILE)
                : RoomMaterials.choose(room, hotel);
        fill(room.left(), 0, room.north(), room.right(), room.height(), room.south(), materials.wall());
        fill(room.left() + 1, 1, room.north() + 1, room.right() - 1, room.height() - 1, room.south() - 1, Surface.AIR);
        fill(room.left(), 0, room.north(), room.right(), 0, room.south(), materials.floor());
        // Shared partitions keep their wall finish where adjacent ceilings meet at different heights.
        int ceilingInset = plan.architecture() != null && plan.architecture().benchmarkFitOut() ? 1 : 0;
        fill(room.left() + ceilingInset, room.height(), room.north() + ceilingInset,
                room.right() - ceilingInset, room.height(), room.south() - ceilingInset, materials.ceiling());

        if (!furnished) {
            anomaly(room);
            return;
        }
        baseboards(room);
        if (!study && !hotel && room.stage() == VisualStage.NEGLECTED && room.effects().materialShift()) {
            set(room.right() - 2, 0, room.south() - 2, Surface.STAINED_CARPET);
            set(room.right() - 3, 0, room.south() - 3, Surface.STAINED_CARPET);
        }
        if (!study && room.stage() == VisualStage.NEGLECTED && room.effects().fractured()) {
            set(room.left() + 2, room.height(), room.north() + 2, Surface.STAINED_CEILING);
            set(room.left() + 3, room.height(), room.north() + 2, Surface.STAINED_CEILING);
        }

        if (plan.architecture() == null || !plan.architecture().meridian()) lights(room, hotel);
        if (plan.architecture() == null || !plan.architecture().refinedVisuals()) details(room, hotel);
        else if (room.template() == RoomTemplate.OPEN_OFFICE || room.template() == RoomTemplate.PRIVATE_OFFICES) {
            set(room.right() - 1, 1, room.north() + 2, Surface.OUTLET, Facing.EAST);
        }
        if (!study && room.stage() == VisualStage.NEGLECTED && room.effects().materialShift() && room.height() >= 4) {
            int y = room.height() - 1;
            int x = room.left() + 1;
            int z = room.north() + 3;
            set(x, y, z, Surface.LEAK_HEAD, Facing.WEST);
            if (y > 2) set(x, y - 1, z, Surface.LEAK_TAIL, Facing.WEST);
        }
        if (plan.architecture() == null) Furnishing.place(this, room, hotel);
        anomaly(room);
        if (room.hasFacade()) {
            insetFacade(room);
        }
    }

    private void insetFacade(Room room) {
        int x0 = room.left() + 2;
        int x1 = Math.min(room.x() - 2, x0 + 4);
        int facadeZ = room.north() + 3;
        // An abandoned upper office front sits inside the room. Far enough off
        // the main axis that its door, glazing and power drops never bar a route.
        for (int x = x0; x <= x1; x++) {
            for (int y = 1; y <= 5; y++) {
                Surface panel = y == 3 || y == 4 ? Surface.GLASS_PARTITION : Surface.PARTITION;
                if (x == x0 || x == x1) panel = Surface.PARTITION;
                if (x == x0 + 1 && y <= 2) panel = y == 1 ? Surface.DOOR_LEAF : Surface.DOOR_LEAF_UPPER;
                set(x, y, facadeZ, panel, Facing.SOUTH);
            }
            set(x, 6, facadeZ, Surface.PIPE);
        }
        set(x1, 3, facadeZ + 1, Surface.EMERGENCY_LIGHT);
    }

    private void baseboards(Room room) {
        int left = room.left() + 1;
        int right = room.right() - 1;
        int near = room.north() + 1;
        int far = room.south() - 1;
        for (int x = left + 1; x < right; x++) {
            set(x, 1, near, Surface.BASEBOARD, Facing.NORTH);
            set(x, 1, far, Surface.BASEBOARD, Facing.SOUTH);
        }
        for (int z = near + 1; z < far; z++) {
            set(left, 1, z, Surface.BASEBOARD, Facing.WEST);
            set(right, 1, z, Surface.BASEBOARD, Facing.EAST);
        }
        set(left, 1, near, Surface.BASEBOARD_CORNER);
        set(right, 1, near, Surface.BASEBOARD_CORNER, Facing.EAST);
        set(right, 1, far, Surface.BASEBOARD_CORNER, Facing.SOUTH);
        set(left, 1, far, Surface.BASEBOARD_CORNER, Facing.WEST);
    }

    private void lights(Room room, boolean hotel) {
        int ceiling = room.height() - 1;
        Surface fixture = switch (room.stage()) {
            case OCCUPIED -> Surface.FLUORESCENT;
            case NEGLECTED -> room.effects().lightFailure() ? Surface.FLUORESCENT_FAULT : Surface.FLUORESCENT;
            case SERVICE -> room.effects().lightFailure() ? Surface.FLUORESCENT_FAULT : Surface.INDUSTRIAL_FIXTURE;
            case INVERTED -> Surface.FLUORESCENT_COLD;
        };
        boolean sconceRoom = hotel && room.stage() != VisualStage.INVERTED && room.template() != RoomTemplate.LAUNDRY;
        for (int x = room.left() + 3; x <= room.right() - 3; x += 4) {
            if (sconceRoom) {
                set(x, 2, room.north() + 1, Surface.HOTEL_SCONCE);
                set(x, 2, room.south() - 1, Surface.HOTEL_SCONCE, Facing.SOUTH);
            } else {
                set(x, ceiling, room.z(), fixture);
                if (room.length() >= 13) set(x, ceiling, room.z() - 3,
                        room.effects().lightFailure() ? Surface.FLUORESCENT_COLD : fixture);
            }
        }
        set(room.right() - 2, ceiling, room.north() + 2, Surface.CEILING_VENT);
        if (room.template() == RoomTemplate.ARRIVAL || room.template() == RoomTemplate.DEPARTURE) {
            set(room.x() - 2, ceiling, room.z() + 2, fixture);
        }
    }

    private void details(Room room, boolean hotel) {
        int left = room.left();
        int north = room.north();
        int right = room.right();
        int south = room.south();
        int ceiling = room.height() - 1;
        set(left + 1, 2, north + 2, hotel ? Surface.GLASS_HIGHLIGHT : Surface.CLOCK, Facing.WEST);
        set(right - 1, 1, north + 2, Surface.OUTLET, Facing.EAST);
        set(left + 1, 2, south - 2, Surface.WALL_VENT, Facing.WEST);
        set(right - 1, 2, south - 2, Surface.LIGHT_SWITCH, Facing.EAST);
        switch (room.template()) {
            case ARRIVAL, RECEPTION -> set(left + 2, 2, north + 1,
                    hotel ? Surface.SUITE_SIGN : Surface.RECEPTION_SIGN);
            case LAUNDRY, SERVICE_HALL -> set(right - 2, 2, north + 1, Surface.SERVICE_SIGN);
            case GUEST_ROOM -> set(right - 2, 2, north + 1, Surface.SUITE_SIGN);
            default -> { }
        }
        if (room.template() == RoomTemplate.ARRIVAL || room.template() == RoomTemplate.INTERCHANGE) {
            set(left + 2, ceiling, north + 1, Surface.CAMERA);
            set(right - 1, 1, south - 3, Surface.EXTINGUISHER, Facing.EAST);
        }
        if (hotel) {
            for (int x = left + 2; x <= right - 2; x++) {
                set(x, ceiling, north + 1, Surface.CROWN);
                set(x, ceiling, south - 1, Surface.CROWN, Facing.SOUTH);
            }
        }
        if (room.stage() == VisualStage.SERVICE || room.stage() == VisualStage.INVERTED) {
            for (int x = left + 2; x <= right - 2; x++) {
                set(x, ceiling, south - 2, Surface.PIPE);
                set(x, ceiling, north + 2, Surface.PIPE);
                if (room.effects().fractured() && x % 3 != 0) {
                    set(x, ceiling, room.z() + 2, Surface.EMPTY_CEILING_GRID);
                    if (room.height() + 1 < Architect.HEIGHT) {
                        set(x, room.height(), room.z() + 2, Surface.AIR);
                        set(x, room.height() + 1, room.z() + 2, Surface.VOID_PANEL);
                    }
                }
            }
            set(right - 1, 2, north + 3, Surface.WALL_PANEL, Facing.EAST);
            for (int z = north + 4; z <= Math.min(north + 6, south - 3); z++) {
                set(right - 1, 2, z, Surface.CONDUIT, Facing.EAST);
            }
            set(left + 1, 2, south - 3, Surface.EMERGENCY_LIGHT, Facing.WEST);
            for (int y = 1; y <= ceiling; y++) set(right - 1, y, north + 2, Surface.VERTICAL_PIPE);
        }
        if (room.stage() == VisualStage.INVERTED) {
            int columnX = right - 2;
            int columnZ = south - 2;
            for (int y = 1; y <= ceiling; y++) set(columnX, y, columnZ, Surface.COLUMN);
            for (int y = 2; y < ceiling; y++) {
                set(left + 1, y, north + 2 + y % 2, Surface.GLASS_HIGHLIGHT, Facing.WEST);
            }
            if (room.effects().displacedFurniture()) {
                // Open wall niches provide shelves underneath objects that appear to defy gravity.
                for (int y = 3; y < ceiling; y += 2) {
                    set(right - 1, y, south - 3, Surface.SHELF, Facing.SOUTH);
                    set(right - 1, y + 1, south - 3, Surface.OFFICE_CHAIR, Facing.EAST);
                }
            }
        }
    }

    private void anomaly(Room room) {
        int x = room.right() - 2;
        int z = room.south() - 2;
        switch (room.anomaly()) {
            case NONE -> { }
            case STREETLIGHT -> {
                fill(x, 1, z, x, Math.min(4, room.height() - 2), z, Surface.STREET_POLE);
                set(x, Math.min(5, room.height() - 1), z, Surface.STREET_HEAD);
            }
            case FALSE_DOOR -> {
                int height = room.stage() == VisualStage.INVERTED ? room.height() - 1 : 2;
                for (int y = 1; y <= height; y++) {
                    set(x, y, room.south() - 1, y == 1 ? Surface.DOOR_LEAF : Surface.DOOR_LEAF_UPPER, Facing.SOUTH);
                }
                set(x + 1, 2, room.south() - 1, Surface.LIGHT_SWITCH, Facing.SOUTH);
            }
            case INDOOR_TREE -> {
                fill(x, 0, z, x, room.height() - 1, z, Surface.TRUNK);
                fill(x - 1, room.height() - 2, z - 1, x + 1, room.height() - 1, z + 1, Surface.LEAVES);
                set(x, room.height() - 2, z, Surface.TRUNK);
            }
            case OVERSIZED_DESK -> {
                for (int dx = Math.max(-2, room.x() + 1 - x); dx <= 0; dx++) {
                    set(x + dx, 1, z, Surface.DESK, Facing.SOUTH);
                    set(x + dx, 2, z, Surface.DESK_TERMINAL, Facing.SOUTH);
                }
            }
            case STRANDED_STAIR -> {
                for (int step = 0; step < Math.min(3, x - room.x()); step++) {
                    fill(x - step, 1, room.south() - 1,
                            x - step, step + 1, room.south() - 1, Surface.CONCRETE);
                }
            }
            case PRISTINE_KIOSK -> {
                fill(x - 1, 1, z, x + 1, 2, z + 1, Surface.OFFICE_PANEL);
                set(x, 3, z, Surface.LIGHT);
            }
        }
    }

    private void corridors(FloorPlan plan) {
        boolean[][] paths = PassageGeometry.footprint(plan.rooms().stream().map(room -> NativeRoom.from(plan, room)).toList(),
                plan.passages());
        paintCorridors(paths, plan.theme() == Theme.HOTEL, plan.depth() >= 30, true);
    }

    private void paintCorridors(boolean[][] paths, boolean hotel, boolean service, boolean legacyLights) {
        Surface wall = service ? Surface.PAINTED_CONCRETE : hotel ? Surface.HOTEL_WALLPAPER : Surface.DRYWALL;
        Surface floor = service ? Surface.VINYL : hotel ? Surface.HOTEL_CARPET : Surface.OFFICE_CARPET;
        for (int x = 1; x < Architect.X_SIZE - 1; x++) {
            for (int z = 1; z < Architect.Z_SIZE - 1; z++) {
                if (!paths[x][z]) continue;
                if (!paths[x - 1][z]) fill(x - 1, 0, z, x - 1, 4, z, wall);
                if (!paths[x + 1][z]) fill(x + 1, 0, z, x + 1, 4, z, wall);
                if (!paths[x][z - 1]) fill(x, 0, z - 1, x, 4, z - 1, wall);
                if (!paths[x][z + 1]) fill(x, 0, z + 1, x, 4, z + 1, wall);
                set(x, 0, z, floor);
                set(x, 4, z, service ? Surface.CONCRETE_CEILING : Surface.CEILING_TILE);
                Facing boundary = !paths[x - 1][z] ? Facing.WEST : !paths[x + 1][z] ? Facing.EAST
                        : !paths[x][z - 1] ? Facing.NORTH : !paths[x][z + 1] ? Facing.SOUTH : null;
                if (boundary != null) {
                    set(x, 1, z, Surface.BASEBOARD, boundary);
                    if (hotel && (x + z) % 7 == 0) set(x, 2, z, Surface.HOTEL_SCONCE, boundary);
                }
                if (legacyLights && boundary == null && (x + z) % 5 == 0) {
                    Facing facing = x >= 2 && x < Architect.X_SIZE - 2 && z >= 2
                            && paths[x - 2][z] && paths[x + 2][z] && !paths[x][z - 2] ? Facing.NORTH : Facing.EAST;
                    set(x, 3, z, service ? Surface.INDUSTRIAL_FIXTURE : Surface.FLUORESCENT, facing);
                }
            }
        }
    }

    private void openPorts(FloorPlan plan, Passage passage) {
        Room a = plan.rooms().get(passage.a());
        Room b = plan.rooms().get(passage.b());
        if (passage.b() - passage.a() == 1) {
            clearDoorTrim(a.right() - 1, a.z(), a.right() - 1, a.z() + 1);
            clearDoorTrim(b.left() + 1, b.z(), b.left() + 1, b.z() + 1);
            clearLane(a.x(), a.z(), a.right() - 1, a.z());
            clearLane(b.left() + 1, b.z(), b.x(), b.z());
            frameX(a.right(), a.z());
            frameX(b.left(), b.z());
        } else {
            clearDoorTrim(a.x(), a.south() - 1, a.x() + 1, a.south() - 1);
            clearDoorTrim(b.x(), b.north() + 1, b.x() + 1, b.north() + 1);
            clearLane(a.x(), a.z(), a.x(), a.south() - 1);
            clearLane(b.x(), b.north() + 1, b.x(), b.z());
            frameZ(a.x(), a.south());
            frameZ(b.x(), b.north());
        }
    }

    private void clearDoorTrim(int x0, int z0, int x1, int z1) {
        if (get(x0, 1, z0) == Surface.BASEBOARD) set(x0, 1, z0, Surface.AIR);
        if (get(x1, 1, z1) == Surface.BASEBOARD) set(x1, 1, z1, Surface.AIR);
    }

    private void clearLane(int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = 1; y <= 2; y++) {
                    if (!get(x, y, z).clearLane()) set(x, y, z, Surface.AIR);
                }
            }
        }
    }

    private void frameX(int x, int z) {
        for (int y = 1; y <= 2; y++) {
            set(x, y, z, Surface.JAMB_LEFT, Facing.EAST);
            set(x, y, z + 1, Surface.JAMB_RIGHT, Facing.EAST);
        }
        set(x, 0, z, Surface.THRESHOLD, Facing.EAST);
        set(x, 0, z + 1, Surface.THRESHOLD, Facing.EAST);
        set(x, 3, z, Surface.DOOR_HEADER, Facing.EAST);
        set(x, 3, z + 1, Surface.DOOR_HEADER, Facing.EAST);
    }

    private void frameZ(int x, int z) {
        for (int y = 1; y <= 2; y++) {
            set(x, y, z, Surface.JAMB_LEFT);
            set(x + 1, y, z, Surface.JAMB_RIGHT);
        }
        set(x, 0, z, Surface.THRESHOLD);
        set(x + 1, 0, z, Surface.THRESHOLD);
        set(x, 3, z, Surface.DOOR_HEADER);
        set(x + 1, 3, z, Surface.DOOR_HEADER);
    }

    void fill(int x0, int y0, int z0, int x1, int y1, int z1, Surface surface) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) set(x, y, z, surface);
            }
        }
    }

    void set(int x, int y, int z, Surface surface) {
        set(x, y, z, surface, Facing.NORTH);
    }

    void set(int x, int y, int z, Surface surface, Facing facing) {
        blocks[index(x, y, z)] = (short) (surface.ordinal() << 2 | facing.ordinal());
    }

    private static int index(int x, int y, int z) {
        return (x * Architect.Z_SIZE + z) * Architect.HEIGHT + y;
    }

    public record Voxel(int x, int y, int z, Surface surface, Facing facing) {}
}
