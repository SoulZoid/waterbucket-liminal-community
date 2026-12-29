package dev.waterbucket.liminal.benchmark;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class Benchmark {
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "benchmark"));
    public static final int BASE = 64;
    public static final int LENGTH = 76;
    public static final int OFFICE = 62;

    private Benchmark() {}

    public static void register() { BenchmarkCollision.register(); }

    public static double left(double z) {
        return z < 27 ? 1.9 * Math.sin(z * Math.PI / 27) : 0;
    }

    public static double width(double z) {
        return z < 27 ? 6.8 : z < 49 ? 15 : 7;
    }

    public static double floor(double z) {
        if (z >= 49 && z < OFFICE) return Math.min(3, (int) (z - 49) * .25);
        if (z >= OFFICE) return 3;
        if (z >= 31 && z < 35) return -(int) (z - 30) * .25;
        if (z >= 35 && z < 44) return -1.25;
        if (z >= 44 && z < 49) return -1.25 + ((int) (z - 44) + 1) * .25;
        return 0;
    }

    public static double ceiling(double z) {
        return z < 27 ? 2.85 : z < 49 ? 8 : z < OFFICE ? 6.2 : 5.2;
    }

    public static void visit(ServerPlayer player, int area) {
        ServerLevel level = player.level().getServer().getLevel(KEY);
        if (level == null) throw new IllegalStateException("Benchmark dimension is unavailable");
        if (!level.getBlockState(new BlockPos(-2, BASE - 3, 0)).is(Blocks.BARRIER)) prepare(level);
        double z = switch (area) { case 2 -> 30.5; case 3 -> 49.5; case 4 -> 64.5; default -> 2.5; };
        player.teleportTo(level, left(z) + width(z) / 2, BASE + Math.max(0, floor(z)) + .05,
                z, java.util.Set.of(), 0, 3, false);
    }

    private static void prepare(ServerLevel level) {
        var pos = new BlockPos.MutableBlockPos();
        var barrier = Blocks.BARRIER.defaultBlockState();
        for (int z = 0; z < LENGTH; z++) {
            int lo = (int) Math.floor(left(z + .5));
            int hi = (int) Math.ceil(left(z + .5) + width(z + .5));
            double floor = floor(z + .5);
            int whole = (int) Math.floor(floor);
            int quarters = (int) Math.round((floor - whole) * 4);
            int support = quarters == 0 ? whole - 1 : whole;
            var floorState = quarters == 0 ? barrier : BenchmarkCollision.height(quarters);
            for (int x = lo; x < hi; x++) {
                level.setBlock(pos.set(x, BASE + support, z), floorState, Block.UPDATE_CLIENTS);
            }
            for (int y = BASE - 2; y <= BASE + (int) ceiling(z + .5); y++) {
                level.setBlock(pos.set(lo - 1, y, z), barrier, Block.UPDATE_CLIENTS);
                level.setBlock(pos.set(hi, y, z), barrier, Block.UPDATE_CLIENTS);
            }
        }
        for (int z : new int[]{0, LENGTH}) {
            for (int x = 0; x <= 15; x++) {
                for (int y = BASE - 1; y < BASE + 8; y++) {
                    level.setBlock(pos.set(x, y, z), barrier, Block.UPDATE_CLIENTS);
                }
            }
        }
        for (int z = 28; z <= 48; z += 4) {
            for (int pier : new int[]{5, 10}) {
                for (int y = BASE; y < BASE + 4; y++) {
                    level.setBlock(pos.set(pier - 1, y, z), BenchmarkCollision.pier(true), Block.UPDATE_CLIENTS);
                    level.setBlock(pos.set(pier, y, z), BenchmarkCollision.pier(false), Block.UPDATE_CLIENTS);
                }
            }
        }
        for (int y = BASE; y < BASE + 3; y++) {
            level.setBlock(pos.set(1, y, 25), barrier, Block.UPDATE_CLIENTS);
        }
        for (int y = BASE + 3; y < BASE + 6; y++) {
            for (int x = 0; x < 4; x++) level.setBlock(pos.set(x, y, 61), barrier, Block.UPDATE_CLIENTS);
            level.setBlock(pos.set(6, y, 61), barrier, Block.UPDATE_CLIENTS);
        }
        for (int z : new int[]{65, 70}) {
            level.setBlockAndUpdate(pos.set(1, BASE + 3, z), LiminalBlocks.state(Surface.DESK_TERMINAL));
            level.setBlockAndUpdate(pos.set(1, BASE + 3, z + 1), LiminalBlocks.state(Surface.OFFICE_CHAIR));
            level.setBlockAndUpdate(pos.set(5, BASE + 3, z), LiminalBlocks.state(Surface.FILING_CABINET));
            level.setBlockAndUpdate(pos.set(3, BASE + 4, z), Blocks.LIGHT.defaultBlockState());
        }
        level.setBlockAndUpdate(pos.set(-2, BASE - 3, 0), barrier);
    }
}
