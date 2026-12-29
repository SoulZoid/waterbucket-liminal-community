package dev.waterbucket.liminal.dimension;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** A network-controlled fixture. Its brightness follows the server block state. */
final class CircuitFixtureBlock extends ArchitecturalBlock {
    CircuitFixtureBlock(Properties properties, Geometry geometry) {
        super(properties, geometry);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }
}
