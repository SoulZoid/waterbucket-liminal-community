package dev.waterbucket.liminal.benchmark;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class BenchmarkCollision extends Block {
    private static final BenchmarkCollision[] QUARTERS = new BenchmarkCollision[3];
    private static BenchmarkCollision leftPier, rightPier;
    private final VoxelShape shape;

    private BenchmarkCollision(Properties properties, VoxelShape shape) {
        super(properties);
        this.shape = shape;
    }

    static void register() {
        for (int quarters = 1; quarters <= 3; quarters++) {
            QUARTERS[quarters - 1] = register("benchmark_floor_" + quarters,
                    box(0, 0, 0, 16, quarters * 4, 16));
        }
        leftPier = register("benchmark_pier_left", box(13.6, 0, 0, 16, 16, 10.4));
        rightPier = register("benchmark_pier_right", box(0, 0, 0, 2.4, 16, 10.4));
    }

    private static BenchmarkCollision register(String path, VoxelShape shape) {
        var id = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", path);
        var key = ResourceKey.create(Registries.BLOCK, id);
        return Registry.register(BuiltInRegistries.BLOCK, key,
                new BenchmarkCollision(Properties.of().setId(key).noOcclusion().strength(-1).noLootTable(), shape));
    }

    static BlockState pier(boolean leftHalf) {
        return (leftHalf ? leftPier : rightPier).defaultBlockState();
    }

    static BlockState height(int quarters) {
        return QUARTERS[quarters - 1].defaultBlockState();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }
}
