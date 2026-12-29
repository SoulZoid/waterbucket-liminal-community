package dev.waterbucket.liminal.foundation;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.LiftLayout;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** A recessed center-opening lift. Both leaves slide behind fixed metal pocket covers. */
public final class LiftFurniture {
    private static final String STEEL = "lift_brushed_steel";
    private static final String LEAF = "lift_leaf";
    private static final String INDICATOR = "lift_indicator";
    private static final String[][] DIGITS = {
            {"a","b","c","d","e","f"}, {"b","c"}, {"a","b","g","e","d"}, {"a","b","g","c","d"},
            {"f","g","b","c"}, {"a","f","g","c","d"}, {"a","f","g","e","c","d"},
            {"a","b","c"}, {"a","b","c","d","e","f","g"}, {"a","b","c","d","f","g"}
    };

    private LiftFurniture() {}

    public static boolean isLeaf(FurnitureInstance piece) {
        return piece.model().asset().id().equals(LEAF);
    }

    public static List<FurnitureInstance> assembly(FloorPlan floor, Pocket pocket, int room) {
        var result = new ArrayList<>(leaves(floor, pocket, room, 0));
        var lift = LiftLayout.at(floor, room);
        result.add(box(pocket, lift, "left cover", STEEL, -1, 0, .13, 1.05, 2.22, .29));
        result.add(box(pocket, lift, "right cover", STEEL, 1.95, 0, .13, 1.05, 2.22, .29));
        result.add(box(pocket, lift, "left return", STEEL, -1, 0, .62, 1.05, 2.22, .23));
        result.add(box(pocket, lift, "right return", STEEL, 1.95, 0, .62, 1.05, 2.22, .23));
        result.add(box(pocket, lift, "header", STEEL, -1, 2.22, .13, 4, .78, .72));
        result.add(box(pocket, lift, "threshold", STEEL, .05, 0, .12, 1.9, .028, .72));
        result.add(box(pocket, lift, "indicator housing", LEAF, .69, 2.39, .053, .62, .26, .078));
        // Use the last two digits of the displayed floor number.
        int floorNumber = Math.floorMod(floor.depth(), 100);
        digit(result, pocket, lift, .84, floorNumber / 10);
        digit(result, pocket, lift, 1.03, floorNumber % 10);
        return List.copyOf(result);
    }

    public static java.util.Map<BlockPos, List<FurnitureInstance>> indexedAssembly(FloorPlan floor, Pocket pocket, int room) {
        var cells = new java.util.LinkedHashMap<BlockPos, List<FurnitureInstance>>();
        for (var piece : assembly(floor, pocket, room)) {
            for (var cell : SharedFurniture.cells(piece)) {
                cells.computeIfAbsent(cell, ignored -> new ArrayList<>()).add(piece);
            }
        }
        return cells;
    }

    private static void digit(List<FurnitureInstance> pieces, Pocket pocket, LiftLayout lift, double x, int value) {
        for (String segment : DIGITS[value]) {
            double dx = switch (segment) { case "b", "c" -> .098; default -> 0; };
            double dy = switch (segment) {
                case "a" -> .16; case "b", "f" -> .086; case "g" -> .078; default -> 0;
            };
            boolean horizontal = segment.equals("a") || segment.equals("d") || segment.equals("g");
            pieces.add(box(pocket, lift, "indicator " + x + segment, INDICATOR, x + dx, 2.445 + dy, .044,
                    horizontal ? .11 : .015, horizontal ? .014 : .073, .010));
        }
    }

    public static boolean open(net.minecraft.world.level.BlockGetter level, FloorPlan floor, Pocket pocket, int room) {
        return opening(level, floor, pocket, room) >= 1;
    }

    public static double opening(net.minecraft.world.level.BlockGetter level, FloorPlan floor, Pocket pocket, int room) {
        var lift = LiftLayout.at(floor, room);
        for (int x = -1; x <= 0; x++) {
            var pos = new BlockPos(pocket.x() + lift.x() + x, Pocket.BASE_Y + 1, pocket.z() + lift.z());
            for (var piece : SharedFurniture.at(level, pos)) {
                if (piece.id().equals(id(pocket, lift, "left leaf"))) return piece.components().getDoubleOr("slide", 0);
            }
        }
        return -1;
    }

    /** Restore the authoritative stopped gate after an interrupted server session. */
    public static void reset(ServerLevel level, FloorPlan floor, Pocket pocket, int room) {
        var lift = LiftLayout.at(floor, room);
        var closed = leaves(floor, pocket, room, 0);
        var ids = closed.stream().map(FurnitureInstance::id).toList();
        var previous = new java.util.LinkedHashMap<UUID, FurnitureInstance>();
        for (int x = -1; x <= 2; x++) {
            var pos = new BlockPos(pocket.x() + lift.x() + x, Pocket.BASE_Y + 1, pocket.z() + lift.z());
            level.getChunkAt(pos);
            for (var piece : SharedFurniture.at(level, pos)) {
                if (ids.contains(piece.id())) previous.put(piece.id(), piece);
            }
        }
        SharedFurniture.replaceAll(level, List.copyOf(previous.values()), closed);
    }

    public static boolean step(ServerLevel level, FloorPlan floor, Pocket pocket, int room,
                               double previous, double next) {
        if (previous == next) return true;
        var moving = leaves(floor, pocket, room, next);
        if (next < previous) {
            for (var leaf : moving) {
                if (!level.getEntities((Entity) null, leaf.renderBounds().deflate(.005),
                        entity -> entity.isAlive() && !entity.isSpectator()).isEmpty()) return false;
            }
        }
        SharedFurniture.replaceAll(level, leaves(floor, pocket, room, previous), moving);
        return true;
    }

    private static List<FurnitureInstance> leaves(FloorPlan floor, Pocket pocket, int room, double open) {
        var lift = LiftLayout.at(floor, room);
        return List.of(leaf(pocket, lift, "left leaf", .01 - .99 * open, open),
                leaf(pocket, lift, "right leaf", 1.037 + .958 * open, open));
    }

    private static FurnitureInstance leaf(Pocket pocket, LiftLayout lift, String part, double x, double open) {
        var door = box(pocket, lift, part, LEAF, x, .028, .50, .953 + .032 * open, 2.19, .082);
        var data = door.components();
        data.putDouble("slide", open);
        return new FurnitureInstance(door.id(), door.model(), door.position(), 0, data);
    }

    private static FurnitureInstance box(Pocket pocket, LiftLayout lift, String part, String asset,
                                         double x, double y, double z, double width, double height, double depth) {
        var data = new CompoundTag();
        data.putDouble("width", width);
        data.putDouble("height", height);
        data.putDouble("depth", depth);
        return new FurnitureInstance(id(pocket, lift, part), FoundationCatalog.get(asset),
                new Vec3(pocket.x() + lift.x() + x, Pocket.BASE_Y + 1 + y, pocket.z() + lift.z() + z), 0, data);
    }

    private static UUID id(Pocket pocket, LiftLayout lift, String part) {
        return UUID.nameUUIDFromBytes((pocket + ":" + lift + ":" + part).getBytes(StandardCharsets.UTF_8));
    }
}
