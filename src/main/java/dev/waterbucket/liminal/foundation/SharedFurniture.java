package dev.waterbucket.liminal.foundation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class SharedFurniture {
    private static FurnitureCellBlock block;
    private static BlockEntityType<FurnitureCell> cellType;
    private SharedFurniture() {}

    public static void register() {
        var id = FoundationCatalog.id("furniture_cell");
        block = Registry.register(BuiltInRegistries.BLOCK, id, new FurnitureCellBlock(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id)).strength(-1).noLootTable().noOcclusion().dynamicShape()
                .pushReaction(PushReaction.BLOCK)));
        cellType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(FurnitureCell::new, block).build());
    }

    static BlockEntityType<FurnitureCell> cellType() { return cellType; }

    public static FurnitureInstance place(ServerLevel level, FurnitureBlock model, Vec3 position, int turn) {
        var instance = new FurnitureInstance(UUID.randomUUID(), model, position, turn, new CompoundTag());
        replace(level, null, instance);
        return instance;
    }

    public static void remove(ServerLevel level, BlockPos cell, UUID id) {
        replace(level, find(level, cell, id), null);
    }

    public static FurnitureInstance move(ServerLevel level, BlockPos cell, UUID id, Vec3 position, int turn) {
        var old = find(level, cell, id);
        var next = new FurnitureInstance(id, old.model(), position, turn, old.components());
        replace(level, old, next);
        return next;
    }

    public static void setComponents(ServerLevel level, BlockPos cell, UUID id, CompoundTag components) {
        var old = find(level, cell, id);
        replace(level, old, new FurnitureInstance(id, old.model(), old.position(), old.turn(), components));
    }

    public static boolean isOfficeDoor(FurnitureInstance instance) {
        return switch (instance.model().asset().id()) {
            case "meridian_d_solid", "meridian_d_solid_open", "meridian_d_vision" -> true;
            default -> OfficeDoor.intermediate(instance);
        };
    }

    public static boolean isOpenOfficeDoor(FurnitureInstance instance) {
        return instance.model().asset().id().equals("meridian_d_solid_open");
    }

    public static boolean isOperableOfficeDoor(FurnitureInstance instance) {
        return (isOpenOfficeDoor(instance) || OfficeDoor.intermediate(instance)
                || instance.model().asset().id().equals("meridian_d_solid"))
                && (instance.turn() == 0 || instance.turn() == 2) && instance.components().contains("frame_z");
    }

    static double[][] collision(FurnitureInstance instance) {
        return isOperableOfficeDoor(instance) ? OfficeDoor.collision(instance) : Drawer.collision(instance);
    }

    private static FurnitureInstance find(BlockGetter level, BlockPos pos, UUID id) {
        return at(level, pos).stream().filter(member -> member.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No such furniture at " + pos.toShortString()));
    }

    public static List<FurnitureInstance> at(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FurnitureCell cell ? cell.members() : List.of();
    }

    static List<BlockPos> cells(FurnitureInstance instance) {
        if (instance == null) return List.of();
        var bounds = instance.renderBounds();
        return BlockPos.betweenClosedStream(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(Math.nextDown(bounds.maxX), Math.nextDown(bounds.maxY), Math.nextDown(bounds.maxZ)))
                .map(BlockPos::immutable).toList();
    }

    static void replace(ServerLevel level, FurnitureInstance old, FurnitureInstance next) {
        replaceAll(level, old == null ? List.of() : List.of(old),
                next == null ? List.of() : List.of(next));
    }

    static void replaceAll(ServerLevel level, List<FurnitureInstance> previous, List<FurnitureInstance> next) {
        var changes = new LinkedHashMap<BlockPos, List<FurnitureInstance>>();
        for (var old : previous) {
            for (var pos : cells(old)) {
                var members = changes.computeIfAbsent(pos, key -> editable(level, key));
                if (!members.removeIf(member -> member.id().equals(old.id()))) {
                    throw new IllegalStateException("Furniture index is missing a member at " + pos.toShortString());
                }
            }
        }
        for (var replacement : next) stage(level, changes, replacement);
        apply(level, changes);
    }

    /** Batch repeated props through one preflight and one shape rebuild per occupied cell. */
    public static void placeGroup(ServerLevel level, FurnitureBlock model, List<Vec3> positions, int turn) {
        var instances = new ArrayList<FurnitureInstance>(positions.size());
        for (var position : positions)
            instances.add(new FurnitureInstance(UUID.randomUUID(), model, position, turn, new CompoundTag()));
        placeAll(level, instances);
    }

    static void placeAll(ServerLevel level, List<FurnitureInstance> instances) {
        var changes = new LinkedHashMap<BlockPos, List<FurnitureInstance>>();
        for (var instance : instances) stage(level, changes, instance);
        apply(level, changes);
    }

    /** Writes one preflighted cell in a workshop chunk, on the server thread. */
    public static void writeGeneratedCell(ServerLevel level, BlockPos pos, List<FurnitureInstance> members) {
        if (members.isEmpty() || members.size() > FurnitureCell.MAX_MEMBERS) {
            throw new IllegalArgumentException("Invalid generated furniture cell");
        }
        if (level.isEmptyBlock(pos)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        if (!(level.getBlockEntity(pos) instanceof FurnitureCell cell)) {
            throw new IllegalStateException("Generated furniture conflicts with architecture at " + pos.toShortString());
        }
        cell.replace(members);
    }

    private static void stage(ServerLevel level, Map<BlockPos, List<FurnitureInstance>> changes, FurnitureInstance instance) {
        for (var pos : cells(instance)) {
            var members = changes.computeIfAbsent(pos, key -> editable(level, key));
            if (members.size() >= FurnitureCell.MAX_MEMBERS) throw new IllegalStateException("Furniture cell capacity reached");
            members.add(instance);
        }
    }

    private static void apply(ServerLevel level, Map<BlockPos, List<FurnitureInstance>> changes) {
        for (Map.Entry<BlockPos, List<FurnitureInstance>> entry : changes.entrySet()) {
            var pos = entry.getKey();
            var members = entry.getValue();
            if (members.isEmpty()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            } else {
                if (level.isEmptyBlock(pos)) level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
                ((FurnitureCell) level.getBlockEntity(pos)).replace(members);
            }
        }
    }

    private static List<FurnitureInstance> editable(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) {
            throw new IllegalStateException("Furniture footprint must be within loaded chunks");
        }
        if (level.getBlockEntity(pos) instanceof FurnitureCell cell) return new ArrayList<>(cell.members());
        if (!level.isEmptyBlock(pos)) throw new IllegalStateException("Furniture space is occupied at " + pos.toShortString());
        return new ArrayList<>();
    }

    public record Target(FurnitureInstance instance, String component) {
        public String label() { return instance.model().asset().id() + (component.isEmpty() ? "" : " · " + component); }
    }

    public static Target target(BlockGetter level, BlockPos pos, Vec3 start, Vec3 end) {
        Target best = null;
        double nearest = Double.POSITIVE_INFINITY;
        var cell = new AABB(pos);
        for (var instance : at(level, pos)) {
            for (var definition : collision(instance)) {
                var box = instance.transform(definition);
                if (!box.intersects(cell)) continue;
                var hit = box.intersect(cell).clip(start, end);
                if (hit.isEmpty() || hit.get().distanceToSqr(start) >= nearest) continue;
                nearest = hit.get().distanceToSqr(start);
                String component = "";
                double anchorDistance = .15 * .15;
                for (var anchor : instance.model().asset().anchors()) {
                    var point = anchor.point();
                    double distance = instance.transform(point[0], point[1], point[2]).distanceToSqr(hit.get());
                    if (distance < anchorDistance) {
                        anchorDistance = distance;
                        component = anchor.name();
                    }
                }
                best = new Target(instance, component);
            }
        }
        return best;
    }
}
