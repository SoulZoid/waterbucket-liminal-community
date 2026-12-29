package dev.waterbucket.liminal.foundation;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.MeridianArchitecture;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.generation.RoomTemplate;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Plans independent shared-cell furniture instances, with an unobstructed aisle between banks. */
public final class OfficeFurniture {
    private final Blueprint shell;
    private final Pocket pocket;
    private final Map<BlockPos, List<FurnitureInstance>> cells = new LinkedHashMap<>();
    private final List<AABB> solids = new ArrayList<>();
    private final List<AABB> mounted = new ArrayList<>();

    private OfficeFurniture(Blueprint shell, Pocket pocket) {
        this.shell = shell;
        this.pocket = pocket;
    }

    public static boolean completeCatalog() {
        return MeridianWorkstation.installed()
                && java.util.stream.Stream.concat(MeridianArchitecture.ASSETS.stream(), java.util.stream.Stream.of(
                        "meridian_l210_locker", "meridian_f200_filing_cabinet", "meridian_f400_filing_cabinet"))
                    .allMatch(id -> FoundationCatalog.get(id) != null);
    }

    public static void requireCatalog() {
        if (!completeCatalog()) {
            throw new IllegalStateException("Office expeditions require the private Meridian office catalog. Install the matching JAR on the server and clients.");
        }
    }

    public static Map<BlockPos, List<FurnitureInstance>> plan(FloorPlan floor, Blueprint shell, Pocket pocket) {
        if (floor.architecture() == null) return Map.of();
        var plan = new OfficeFurniture(shell, pocket);
        if (floor.architecture().meridian()) {
            requireCatalog();
            plan.mount(floor);
            if (floor.architecture().refinedVisuals()) {
                for (int room : List.of(floor.entry(), floor.exit())) {
                    LiftFurniture.assembly(floor, pocket, room).forEach(plan::stageMount);
                }
            }
        }
        for (var room : floor.rooms()) {
            plan.solids.clear();
            plan.solids.addAll(plan.mounted);
            plan.room(floor, room);
        }
        return plan.cells;
    }

    public static void restoreClosedDoors(Map<BlockPos, List<FurnitureInstance>> cells, java.util.Set<UUID> closed) {
        if (closed.isEmpty()) return;
        var doors = cells.values().stream().flatMap(List::stream).distinct()
                .filter(door -> closed.contains(door.id()) && SharedFurniture.isOperableOfficeDoor(door)).toList();
        for (var open : doors) {
            for (var position : SharedFurniture.cells(open)) {
                cells.get(position).remove(open);
            }
            var replacement = OfficeDoor.closedPose(open);
            for (var position : SharedFurniture.cells(replacement)) {
                cells.computeIfAbsent(position, ignored -> new ArrayList<>()).add(replacement);
            }
        }
        cells.values().removeIf(List::isEmpty);
    }

    private void mount(FloorPlan floor) {
        int index = 0;
        for (var mount : MeridianArchitecture.mounts(floor)) {
            var model = FoundationCatalog.get(mount.asset());
            var size = model.asset().size();
            double width = size[mount.turn() % 2 == 0 ? 0 : 2];
            boolean wideDoor = floor.architecture().finishedOpenings()
                    && mount.mounting() == MeridianArchitecture.Mounting.OPEN_DOOR;
            if (wideDoor) width *= 1.39;
            double depth = size[mount.turn() % 2 == 0 ? 2 : 0];
            boolean recessed = mount.mounting() == MeridianArchitecture.Mounting.CEILING;
            double y = recessed ? mount.y() - size[1] * .23 : mount.y();
            double z = switch (mount.mounting()) {
                case OPEN_DOOR -> mount.turn() == 0 ? mount.z() - .103 : mount.z() - depth + .103;
                default -> mount.z() - depth / 2;
            };
            // The held-open leaf sits to one side of the frame. Center the clear passage.
            double x = mount.x() - width / 2;
            if (mount.mounting() == MeridianArchitecture.Mounting.OPEN_DOOR) {
                double reveal = wideDoor ? .125 : .08;
                x += mount.turn() == 0 ? -reveal : reveal;
            }
            boolean finished = floor.architecture().finishedOpenings();
            boolean window = mount.asset().equals(MeridianArchitecture.SMALL_WINDOW)
                    || mount.asset().equals(MeridianArchitecture.LARGE_WINDOW);
            if (finished && window) y += (2 - size[1]) / 2;
            var position = new Vec3(pocket.x() + x, Pocket.BASE_Y + y, pocket.z() + z);
            var key = "mount:" + pocket + ":" + floor.seed() + ":" + floor.depth() + ":" + index++;
            var components = new CompoundTag();
            if (recessed) components.putDouble("height", .23);
            if (finished && mount.mounting() == MeridianArchitecture.Mounting.OPEN_DOOR) {
                // Scale mesh, cell coverage, jambs and physical proxies as one assembly.
                components.putDouble("width", 1.39);
                components.putDouble("height", 1.18);
                components.putDouble("frame_z", pocket.z() + mount.z());
            }
            var piece = new FurnitureInstance(id(key), model, position, mount.turn(), components);
            stageMount(piece);
            if (finished && (window || mount.mounting() == MeridianArchitecture.Mounting.OPEN_DOOR)) {
                int apertureWidth = mount.asset().equals(MeridianArchitecture.LARGE_WINDOW) ? 3 : 2;
                double left = pocket.x() + mount.x() - apertureWidth / 2.0;
                double right = left + apertureWidth;
                double bottom = Pocket.BASE_Y + (window ? 2 : 1);
                double top = Pocket.BASE_Y + 4;
                double wallZ = pocket.z() + Math.floor(mount.z());
                // Embed the casings in the reveal, closing the small margins between mesh extents and proxies.
                double leftJamb = position.x + .023;
                double rightJamb = position.x + width - .023;
                double header = position.y + size[1] * piece.scale().y - .015;
                infill(key + ":left", left, bottom, wallZ, leftJamb - left, top - bottom);
                infill(key + ":right", rightJamb, bottom, wallZ, right - rightJamb, top - bottom);
                infill(key + ":head", leftJamb, header, wallZ, rightJamb - leftJamb, top - header);
                if (window) infill(key + ":sill", leftJamb, bottom, wallZ, rightJamb - leftJamb, position.y - bottom + .015);
            }
        }
    }

    private static UUID id(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private void infill(String key, double x, double y, double z, double width, double height) {
        if (width <= 1e-6 || height <= 1e-6) return;
        var dimensions = new CompoundTag();
        dimensions.putDouble("width", width);
        dimensions.putDouble("height", height);
        stageMount(new FurnitureInstance(id(key), FoundationCatalog.get("opening_infill"),
                new Vec3(x, y, z), 0, dimensions));
    }

    private void stageMount(FurnitureInstance piece) {
        for (var pos : SharedFurniture.cells(piece)) {
            var existing = shell.get(pos.getX() - pocket.x(), pos.getY() - Pocket.BASE_Y, pos.getZ() - pocket.z());
            if (existing != Surface.AIR) {
                throw new IllegalStateException("Meridian mounting " + piece.model().asset().id() + " conflicts with "
                        + existing + " at " + pos.toShortString());
            }
            cells.computeIfAbsent(pos, ignored -> new ArrayList<>()).add(piece);
        }
        for (var shape : piece.model().asset().collision()) mounted.add(piece.transform(shape));
    }

    private void room(FloorPlan floor, FloorPlan.Room room) {
        int phase = Math.floorMod(floor.seed() + room.id(), 3);
        int x = room.left() + 4, z = room.north() + 4;
        switch (room.template()) {
            case OPEN_OFFICE -> {
                if (floor.architecture().fitted()) {
                    cubicleBanks(floor, room, phase);
                    for (int i = 0; i < 4; i++)
                        item(floor, room, "meridian_l210_locker", room.left()+2+i, room.north()+2, 0);
                    return;
                }
                int portal = floor.architecture().primary(room.id()).x();
                int rowPitch = phase == 2 ? 6 : 5;
                double sharedPitch = floor.architecture().meridian() ? MeridianWorkstation.sharedPitch() : 1.57;
                for (int row = z; row <= room.south() - 4; row += rowPitch) {
                    int turn = ((row - z) / rowPitch) % 2 == 0 ? 0 : 2;
                    int direction = turn == 0 ? 1 : -1;
                    double column = turn == 0 ? x : room.right() - 3;
                    boolean share = false;
                    int seats = 0;
                    while (column >= x && column <= room.right() - 3) {
                        boolean aisle = Math.abs(column - portal) < 2.5 || Math.abs(column - room.x() - 2) < 2.25;
                        if (!aisle && station(floor, room, column, row, turn, true, share)) {
                            seats++;
                            share = phase != 1 || seats % 2 != 0;
                        } else {
                            share = false;
                        }
                        column += direction * (share ? sharedPitch : 2.35);
                    }
                }
            }
            case PRIVATE_OFFICES -> {
                if (floor.architecture().benchmarkFitOut()) {
                    // Keep the door approach open and use the rear wall as the service edge.
                    double desk = room.x() + .5;
                    double rear = room.south() - 2.1;
                    double filing = desk + (phase == 0 ? -2.3 : 1.6);
                    if (!station(floor, room, desk, rear, 2, false, false)
                            || !item(floor, room, "meridian_f400_filing_cabinet", filing, rear, 2)) {
                        throw new IllegalStateException("Could not fit the private office assembly");
                    }
                } else if (floor.architecture().fitted()) {
                    double desk = phase == 0 ? room.left() + 4.5 : room.right() - 4.5;
                    station(floor, room, desk, room.south() - 3, 0, false, false);
                    double filing = phase == 0 ? desk + 2 : desk - 2;
                    item(floor, room, "meridian_f400_filing_cabinet", filing, room.south() - 3, 2);
                } else {
                    station(floor, room, x + 2, room.z(), phase, false, false);
                }
            }
            case EXECUTIVE_OFFICE -> {
                station(floor, room, room.x() + 2, room.south() - 5, 2, false, false);
                for (int i = 0; i < 4; i++)
                    item(floor, room, "meridian_f400_filing_cabinet", room.right()-3, room.south()-4-i, 1);
                for (int i = 0; i < 2; i++)
                    item(floor, room, "meridian_task_210_chair_optimized", room.x()+i*1.5, room.south()-9, 0);
                item(floor, room, "meridian_task_210_chair_optimized", room.x() + 1, room.south() - 7, 0);
                item(floor, room, "meridian_f400_filing_cabinet", x - 1, room.south() - 3, 2);
            }
            case RECEPTION -> {
                station(floor, room, x + 3, room.south() - 5, 2, false, false);
                if (floor.architecture().refinedVisuals()) {
                    // Waiting seats face across the room, outside the lift and arrival lanes.
                    for (int k = 0; k < 3; k++)
                        item(floor, room, "meridian_task_210_chair_optimized", room.left() + 2,
                                room.z() - 3 + 1.25 * k, 1);
                }
            }
            case CONFERENCE -> {
                if (floor.architecture().refinedVisuals()) {
                    if (floor.depth() == 0) {
                        int table = dev.waterbucket.liminal.generation.MeetingRoom.plan(floor, room).tableZ();
                        for (double dx : new double[]{-2.4, -.9, .6, 2.1}) {
                            item(floor, room, "meridian_task_210_chair_optimized", room.x() + dx, table - .82, 0);
                            item(floor, room, "meridian_task_210_chair_optimized", room.x() + dx, table + 2.16, 2);
                        }
                    }
                    return;
                }
                int table = room.z() + (((floor.seed() >>> room.id()) & 1) == 0 ? 1 : -1);
                for (int dx = -2; dx <= 2; dx += 2) {
                    item(floor, room, "meridian_task_210_chair_optimized", room.x() + dx, table - 1, 0);
                    item(floor, room, "meridian_task_210_chair_optimized", room.x() + dx, table + 1, 2);
                }
            }
            case PRINT_ROOM -> {
                if (floor.architecture().refinedVisuals()) {
                    // Collation desk and archive files leave the stocked drawers and centre aisle free.
                    double edge = room.right() - 3;
                    station(floor, room, edge, room.z(), 1, false, false);
                    for (int k = 0; k < 3; k++)
                        item(floor, room, "meridian_f400_filing_cabinet", edge, room.north() + 2 + k, 1);
                }
                var model = FoundationCatalog.get("meridian_f200_filing_cabinet");
                if (model == null) return;
                int stocked = new java.util.SplittableRandom(floor.seed() ^ 0xF200L).nextInt(6);
                for (int k = 0; k < 3; k++) {
                    var data = new CompoundTag();
                    // The combined disposable overlay replaces one empty case. Leave
                    // the original stocked cabinet and its identity intact.
                    if (Interactive.CATALOG.containsKey("cabinet") && k==(stocked/2+1)%3) {
                        var parts = Interactive.assembly(origin(x+k,z-2),"cabinet",ids(floor,room,x+k,z-2));
                        if (phase==0) {
                            var leaf = parts.get(1+stocked%2);
                            var stock = leaf.components();
                            stock.putInt(DrawerLoot.CELL,1);
                            parts.set(1+stocked%2,new FurnitureInstance(leaf.id(),leaf.model(),leaf.position(),0,stock));
                        }
                        if (accept(room,parts)) continue;
                    }
                    if (stocked / 2 == k) data.putInt(DrawerLoot.CELL, 1 + stocked % 2);
                    accept(room, List.of(new FurnitureInstance(ids(floor, room, x + k, z - 2).apply(0),
                            model, origin(x + k, z - 2), 0, data)));
                }
            }
            case STORAGE -> {
                // The north threshold can occupy any of five columns. Keep its entire apron clear.
                boolean rear = floor.architecture().refinedVisuals();
                for (int k = 0; k < 3; k++)
                    item(floor, room, "meridian_l210_locker", x - 2 + k,
                            rear ? room.south() - 3 : z - 2, rear ? 2 : 0);
            }
            default -> { }
        }
    }

    private void cubicleBanks(FloorPlan floor, FloorPlan.Room room, int variant) {
        // Reserve a continuous aisle between both portals, with identical bank edges on every row.
        var ports = floor.architecture().ports().stream().filter(p -> p.room() == room.id()).toList();
        int aisleLeft = ports.stream().mapToInt(p -> p.x()).min().orElseThrow() - 2;
        int aisleRight = ports.stream().mapToInt(p -> p.x()).max().orElseThrow() + 4;
        int pitch = variant == 0 ? 5 : 6;
        double seatPitch = MeridianWorkstation.sharedPitch() * (floor.architecture().refinedVisuals() ? MeridianWorkstation.DESK_PLAN_SCALE : 1);
        for (int row = room.north() + 4; row <= room.south() - 4; row += pitch) {
            int turn = (row - room.north() - 4) / pitch % 2 == 0 ? 0 : 2;
            bank(floor, room, room.left() + 3, aisleLeft, row, turn, seatPitch);
            bank(floor, room, aisleRight, room.right() - 3, row, turn, seatPitch);
        }
    }

    private void bank(FloorPlan floor, FloorPlan.Room room, int left, int right, int row, int turn, double pitch) {
        if (right < left) return;
        int count = 1 + (int) ((right - left) / pitch);
        double x = (left + right - (count - 1) * pitch) / 2;
        if (turn == 2) x += (count - 1) * pitch;
        boolean shared = false;
        for (int seat = 0; seat < count; seat++) {
            shared = station(floor, room, x, row, turn, true, shared);
            x += turn == 0 ? pitch : -pitch;
        }
    }

    private IntFunction<UUID> ids(FloorPlan floor, FloorPlan.Room room, double x, double z) {
        String key = floor.seed() + ":" + floor.depth() + ":" + pocket.x() + ":" + pocket.z()
                + ":" + room.id() + ":" + x + ":" + z + ":";
        return part -> UUID.nameUUIDFromBytes((key + part).getBytes(StandardCharsets.UTF_8));
    }

    private Vec3 origin(double x, double z) {
        return new Vec3(pocket.x() + x, Pocket.BASE_Y + 1, pocket.z() + z);
    }

    private boolean station(FloorPlan floor, FloorPlan.Room room, double x, double z, int turn,
                            boolean cubicle, boolean sharedSide) {
        if (!MeridianWorkstation.installed()) return false;
        boolean poweredScreen = floor.architecture().fitted() && room.template() == RoomTemplate.PRIVATE_OFFICES;
        return accept(room, MeridianWorkstation.assembly(origin(x, z), turn, cubicle, poweredScreen, sharedSide,
                floor.architecture().refinedVisuals(), ids(floor, room, x, z)));
    }

    private boolean item(FloorPlan floor, FloorPlan.Room room, String asset, double x, double z, int turn) {
        var model = FoundationCatalog.get(asset);
        return model != null && accept(room, List.of(new FurnitureInstance(ids(floor, room, x, z).apply(0), model,
                origin(x, z), turn, new CompoundTag())));
    }

    private boolean accept(FloorPlan.Room room, List<FurnitureInstance> group) {
        return AssemblyPlacement.stage(group, pos -> {
            int x = pos.getX() - pocket.x(), z = pos.getZ() - pocket.z();
            return x > room.left() && x < room.right() && z > room.north() && z < room.south()
                    && shell.get(x, pos.getY() - Pocket.BASE_Y, z) == Surface.AIR;
        }, solids, cells);
    }
}
