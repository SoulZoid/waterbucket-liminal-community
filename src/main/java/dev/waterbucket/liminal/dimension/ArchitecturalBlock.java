package dev.waterbucket.liminal.dimension;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.waterbucket.liminal.generation.Facing;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

class ArchitecturalBlock extends Block {
    private final VoxelShape[] outlines = new VoxelShape[4];
    private final boolean solid;

    ArchitecturalBlock(Properties properties, Geometry geometry) {
        super(properties.noOcclusion());
        solid = geometry.solid();
        for (Facing facing : Facing.values()) {
            VoxelShape shape = Shapes.empty();
            for (double[] source : geometry.boxes()) {
                double[] bounds = source;
                for (int i = 0; i < facing.ordinal(); i++) {
                    bounds = new double[]{16 - bounds[5], bounds[1], bounds[0],
                            16 - bounds[2], bounds[4], bounds[3]};
                }
                shape = Shapes.or(shape, box(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]));
            }
            outlines[facing.ordinal()] = shape.optimize();
        }
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        int index = switch (direction) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException("Expected horizontal architecture");
        };
        return outlines[index];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return solid ? getShape(state, level, pos, context) : Shapes.empty();
    }

    record Geometry(boolean solid, double[][] boxes) {
        static Map<String, Geometry> read() {
            var stream = Objects.requireNonNull(ArchitecturalBlock.class.getResourceAsStream(
                    "/assets/waterbucket_liminal/geometry.json"), "Missing architectural geometry");
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return new Gson().fromJson(reader, new TypeToken<Map<String, Geometry>>() {}.getType());
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException("Could not read architectural geometry", failure);
            }
        }
    }
}
