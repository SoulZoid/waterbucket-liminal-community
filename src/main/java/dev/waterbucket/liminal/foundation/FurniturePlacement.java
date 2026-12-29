package dev.waterbucket.liminal.foundation;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class FurniturePlacement {
    private FurniturePlacement() {}

    public static Map<BlockPos, BlockState> cells(BlockPos origin, FurnitureBlock item, int turn, int dx, int dz) {
        if (!item.usesLegacyCells()) throw new IllegalArgumentException("Use the shared editor for this asset");
        var asset = item.asset();
        var result = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < asset.height(); y++) for (int z = 0; z < asset.depth(turn, dz); z++) {
            for (int x = 0; x < asset.width(turn, dx); x++) {
                result.put(origin.offset(x, y, z), item.state(turn, dx, dz, FurnitureBlock.part(x, y, z)));
            }
        }
        return result;
    }

    public static void place(ServerLevel level, BlockPos origin, FurnitureBlock item, int turn, int dx, int dz) {
        replace(level, Map.of(), cells(origin, item, turn, dx, dz));
    }

    public static void adjust(ServerLevel level, BlockPos cell, int turn, int dx, int dz) {
        var state = level.getBlockState(cell);
        var item = get(state);
        var origin = FurnitureBlock.anchor(cell, state);
        replace(level, existing(level, origin, item), cells(origin, item, turn, dx, dz));
    }

    public static void remove(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        var item = get(state);
        replace(level, existing(level, FurnitureBlock.anchor(cell, state), item), Map.of());
    }

    private static FurnitureBlock get(BlockState state) {
        if (state.getBlock() instanceof FurnitureBlock item) return item;
        throw new IllegalArgumentException("Select a foundation furniture cell");
    }

    private static Map<BlockPos, BlockState> existing(ServerLevel level, BlockPos origin, FurnitureBlock item) {
        var root = level.getBlockState(origin);
        if (root.getBlock() != item || root.getValue(FurnitureBlock.PART) != 0) {
            throw new IllegalStateException("The furniture anchor is missing");
        }
        return cells(origin, item, root.getValue(FurnitureBlock.TURN),
                root.getValue(FurnitureBlock.OFFSET_X), root.getValue(FurnitureBlock.OFFSET_Z));
    }

    private static void replace(ServerLevel level, Map<BlockPos, BlockState> old, Map<BlockPos, BlockState> next) {
        for (var entry : old.entrySet()) {
            if (level.getBlockState(entry.getKey()) != entry.getValue()) throw new IllegalStateException("Furniture footprint was modified");
        }
        for (var pos : next.keySet()) {
            if (!level.isInWorldBounds(pos) || !old.containsKey(pos) && !level.isEmptyBlock(pos)) {
                throw new IllegalStateException("Furniture space is occupied at " + pos.toShortString());
            }
        }
        old.keySet().stream().filter(pos -> !next.containsKey(pos))
                .forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL));
        next.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL));
    }
}
