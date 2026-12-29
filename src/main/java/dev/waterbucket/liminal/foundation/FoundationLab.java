package dev.waterbucket.liminal.foundation;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class FoundationLab {
    public static final int FLOOR = 64;
    public static final List<Sector> ROOMS = List.of(
            new Sector("lit_room", 128, 143, 0, 13),
            new Sector("blind_corridor", 144, 155, 3, 12),
            new Sector("dark_room", 151, 168, 13, 28));
    private static final BlockPos MARKER = new BlockPos(128, FLOOR - 1, -1);
    private static final List<Portal> PORTALS = List.of(new Portal(0, 1, new BlockPos(144, FLOOR + 1, 4)),
            new Portal(1, 2, new BlockPos(154, FLOOR + 1, 12)));

    public record Sector(String name, int minX, int maxX, int minZ, int maxZ) {
        public boolean contains(double x, double z) { return x >= minX && x < maxX + 1 && z >= minZ && z < maxZ + 1; }
    }
    private record Portal(int first, int second, BlockPos door) {}

    private FoundationLab() {}

    public static boolean enabled() { return Boolean.getBoolean("waterbucket_liminal.foundation_lab"); }

    public static boolean contains(double x, double y, double z) {
        return x >= 127 && x < 170 && y >= FLOOR - 1 && y < FLOOR + 7 && z >= -1 && z < 30
                || FoundationStress.contains(x, y, z);
    }

    public static boolean interior(int x, int z) {
        return ROOMS.getFirst().contains(x, z) || ROOMS.getLast().contains(x, z)
                || x >= 144 && x <= 155 && z >= 3 && z <= 5
                || x >= 153 && x <= 155 && z >= 6 && z <= 12;
    }

    public static boolean shell(BlockState state) {
        return state.is(LiminalBlocks.state(Surface.OFFICE_PANEL).getBlock())
                || state.is(LiminalBlocks.state(Surface.OFFICE_CARPET).getBlock())
                || state.is(LiminalBlocks.state(Surface.CEILING_TILE).getBlock())
                || state.is(Blocks.SPRUCE_DOOR);
    }

    public static void visit(ServerPlayer player) {
        var level = player.serverLevel().getServer().getLevel(Benchmark.KEY);
        if (level == null) throw new IllegalStateException("The isolated benchmark dimension is unavailable");
        if (!level.getBlockState(MARKER).is(Blocks.BARRIER)) build(level);
        player.teleportTo(level, 131.5, FLOOR + 1, 9.5, Set.of(), 180, 10, false);
    }

    public static void requireEditor(ServerLevel level, BlockPos origin) {
        if (!level.dimension().equals(Benchmark.KEY) || origin.getY() < FLOOR + 1 || origin.getY() > FLOOR + 3
                || !interior(origin.getX(), origin.getZ())) {
            throw new IllegalArgumentException("Select an interior cell in the foundation lab");
        }
    }

    public static String sectors(Level level, double x, double z) {
        int visible = 0;
        for (int i = 0; i < ROOMS.size(); i++) if (ROOMS.get(i).contains(x, z)) visible |= 1 << i;
        if (visible == 0) return "outside the fixture sectors";
        for (int i = 0; i < PORTALS.size(); i++) for (var portal : PORTALS) {
            int edge = 1 << portal.first | 1 << portal.second;
            var door = level.getBlockState(portal.door);
            if ((visible & edge) != 0 && (!door.hasProperty(DoorBlock.OPEN) || door.getValue(DoorBlock.OPEN))) visible |= edge;
        }
        var names = new java.util.ArrayList<String>();
        for (int i = 0; i < ROOMS.size(); i++) if ((visible & (1 << i)) != 0) names.add(ROOMS.get(i).name);
        return String.join(", ", names);
    }

    static void build(ServerLevel level) {
        var panel = LiminalBlocks.state(Surface.OFFICE_PANEL);
        var floor = LiminalBlocks.state(Surface.OFFICE_CARPET);
        var roof = LiminalBlocks.state(Surface.CEILING_TILE);
        for (int x = 127; x < 170; x++) for (int z = -1; z < 30; z++) {
            if (interior(x, z)) {
                put(level, x, FLOOR, z, floor);
                put(level, x, FLOOR + 5, z, roof);
            } else if (interior(x - 1, z) || interior(x + 1, z) || interior(x, z - 1) || interior(x, z + 1)) {
                for (int y = FLOOR; y <= FLOOR + 5; y++) put(level, x, y, z, panel);
            }
        }
        for (var portal : PORTALS) {
            boolean east = portal.first == 0;
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) {
                for (int offset : new int[]{-1, 1}) {
                    var edge = portal.door.offset(east ? 0 : offset, 0, east ? offset : 0).atY(y);
                    level.setBlock(edge, panel, Block.UPDATE_CLIENTS);
                }
                if (y >= FLOOR + 3) level.setBlock(portal.door.atY(y), panel, Block.UPDATE_CLIENTS);
            }
            var door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, east ? Direction.EAST : Direction.SOUTH);
            level.setBlock(portal.door, door, Block.UPDATE_CLIENTS);
            level.setBlock(portal.door.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        }
        for (int x = 130; x < 144; x += 5) for (int z : new int[]{2, 10}) {
            put(level, x, FLOOR + 4, z, LiminalBlocks.state(Surface.OFFICE_FIXTURE).setValue(BlockStateProperties.LIT, true));
        }
        var sample = FoundationCatalog.get("test_bench");
        if (sample != null) {
            for (int x : new int[]{130, 134, 138}) FurniturePlacement.place(level, new BlockPos(x, FLOOR + 1, 5), sample, 0, 0, 1);
            for (int x : new int[]{152, 156, 160}) FurniturePlacement.place(level, new BlockPos(x, FLOOR + 1, 17), sample, 0, 1, 0);
            for (int x : new int[]{154, 159, 164}) FurniturePlacement.place(level, new BlockPos(x, FLOOR + 1, 23), sample, 0, 1, 0);
            FurniturePlacement.place(level, new BlockPos(164, FLOOR + 1, 19), sample, 1, 0, 0);
        }
        level.setBlock(MARKER, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void put(ServerLevel level, int x, int y, int z, BlockState state) {
        level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
    }
}
