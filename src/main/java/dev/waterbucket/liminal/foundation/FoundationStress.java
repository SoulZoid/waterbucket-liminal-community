package dev.waterbucket.liminal.foundation;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class FoundationStress {
    public static final int LIMIT = 1000;
    private static final int X = 192, WIDTH = 34, DEPTH = 42;
    private static final BlockPos MARKER = new BlockPos(X, FoundationLab.FLOOR - 1, 0);

    private FoundationStress() {}

    public static boolean contains(double x, double y, double z) {
        return x >= X && x < X + WIDTH && y >= FoundationLab.FLOOR
                && y <= FoundationLab.FLOOR + 6 && z >= 0 && z < DEPTH * 5;
    }

    public static BlockPos anchor(int index) {
        int room = index / 200, inRoom = index % 200;
        return new BlockPos(X + 2 + inRoom % 10 * 3, FoundationLab.FLOOR + 1, room * DEPTH + 2 + inRoom / 10 * 2);
    }

    public static void populate(ServerPlayer player, int count) {
        var level = player.serverLevel();
        if (!level.dimension().equals(Benchmark.KEY)) throw new IllegalStateException("Enter the foundation lab first");
        var bench = FoundationCatalog.get("test_bench");
        if (bench == null) throw new IllegalStateException("The disposable test bench asset is required");
        if (!level.getBlockState(MARKER).is(Blocks.BARRIER)) build(level);
        for (int i = 0; i < LIMIT; i++) {
            var origin = anchor(i);
            boolean present = level.getBlockState(origin).getBlock() == bench;
            if (i < count && !present) FurniturePlacement.place(level, origin, bench, 0, 1, 0);
            if (i >= count && present) FurniturePlacement.remove(level, origin);
        }
        player.teleportTo(level, X + 16.5, FoundationLab.FLOOR + 1, 9.5, Set.of(), 180, 8, false);
    }

    private static void build(ServerLevel level) {
        var wall = LiminalBlocks.state(Surface.OFFICE_PANEL);
        var floor = LiminalBlocks.state(Surface.OFFICE_CARPET);
        var roof = LiminalBlocks.state(Surface.CEILING_TILE);
        var pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 5 * DEPTH; z++) for (int x = 0; x < WIDTH; x++) {
            level.setBlock(pos.set(X + x, FoundationLab.FLOOR, z), floor, Block.UPDATE_CLIENTS);
            level.setBlock(pos.set(X + x, FoundationLab.FLOOR + 5, z), roof, Block.UPDATE_CLIENTS);
            if (x == 0 || x == WIDTH - 1 || z % DEPTH == 0 || z % DEPTH == DEPTH - 1) {
                for (int y = 1; y < 5; y++) level.setBlock(pos.set(X + x, FoundationLab.FLOOR + y, z), wall, Block.UPDATE_CLIENTS);
            }
        }
        level.setBlock(MARKER, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
