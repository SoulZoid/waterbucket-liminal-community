package dev.waterbucket.liminal.dimension;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** A rare ballast surge in an already-ticking room, followed by a return to its idle light. */
final class FaultFixtureBlock extends ArchitecturalBlock {
    FaultFixtureBlock(Properties properties, Geometry geometry) {
        super(properties.randomTicks(), geometry);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
        if (!level.dimension().equals(ComplexDimension.KEY) || state.getValue(BlockStateProperties.LIT)) return;
        level.setBlock(position, state.setValue(BlockStateProperties.LIT, true), Block.UPDATE_CLIENTS);
        level.scheduleTick(position, this, 2 + random.nextInt(4));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
        if (state.getValue(BlockStateProperties.LIT)) {
            level.setBlock(position, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_CLIENTS);
        }
    }
}
