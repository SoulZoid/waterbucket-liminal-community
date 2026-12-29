package dev.waterbucket.liminal.foundation;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A furniture instance is the same saved block state at each occupied cell, with a part index. */
public class FurnitureBlock extends Block {
    public static final IntegerProperty TURN = IntegerProperty.create("turn", 0, 3);
    public static final IntegerProperty OFFSET_X = IntegerProperty.create("offset_x", 0, 3);
    public static final IntegerProperty OFFSET_Z = IntegerProperty.create("offset_z", 0, 3);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 47);

    private record Geometry(VoxelShape collision, VoxelShape occlusion) {}
    private static final Geometry EMPTY_GEOMETRY = new Geometry(Shapes.empty(), Shapes.empty());

    private final FoundationCatalog.Asset asset;
    private final Map<BlockState, Geometry> shapes = new ConcurrentHashMap<>();

    FurnitureBlock(Properties properties, FoundationCatalog.Asset asset) {
        super(properties);
        this.asset = asset;
        var state = stateDefinition.any().setValue(TURN, 0);
        registerDefaultState(state.hasProperty(PART)
                ? state.setValue(OFFSET_X, 0).setValue(OFFSET_Z, 0).setValue(PART, 0) : state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TURN, OFFSET_X, OFFSET_Z, PART);
    }

    public FoundationCatalog.Asset asset() { return asset; }
    public boolean usesLegacyCells() { return defaultBlockState().hasProperty(PART); }

    public BlockState state(int turn, int x, int z, int part) {
        var state = defaultBlockState().setValue(TURN, turn);
        return usesLegacyCells() ? state.setValue(OFFSET_X, x).setValue(OFFSET_Z, z).setValue(PART, part) : state;
    }

    public static int part(int x, int y, int z) {
        // The original 3 × 2 × 3 footprint keeps its saved part IDs.
        if (y == 2) return 32 + x + 4 * z;
        if (z == 3) return 24 + x + 4 * y;
        if (x == 3) return 18 + z + 3 * y;
        return x + 3 * z + 9 * y;
    }

    public static BlockPos partOffset(int part) {
        if (part < 18) return new BlockPos(part % 3, part / 9, part / 3 % 3);
        if (part < 24) return new BlockPos(3, (part - 18) / 3, (part - 18) % 3);
        if (part < 32) return new BlockPos((part - 24) % 4, (part - 24) / 4, 3);
        return new BlockPos((part - 32) % 4, 2, (part - 32) / 4);
    }

    public static BlockPos anchor(BlockPos cell, BlockState state) { return cell.subtract(partOffset(state.getValue(PART))); }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return !usesLegacyCells() || state.getValue(PART) == 0 ? RenderShape.MODEL : RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return geometry(state).collision();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return geometry(state).collision();
    }

    public VoxelShape opticalShape(BlockState state) { return geometry(state).occlusion(); }

    private Geometry geometry(BlockState state) {
        if (!usesLegacyCells()) return EMPTY_GEOMETRY;
        return shapes.computeIfAbsent(state, key -> new Geometry(shape(key, asset.collision()), shape(key, asset.occlusion())));
    }

    private VoxelShape shape(BlockState state, double[][] boxes) {
        var cell = partOffset(state.getValue(PART));
        int turn = state.getValue(TURN);
        double offsetX = state.getValue(OFFSET_X) / 4.0 - cell.getX();
        double offsetZ = state.getValue(OFFSET_Z) / 4.0 - cell.getZ();
        VoxelShape shape = Shapes.empty();
        for (var box : boxes) {
            double x0 = asset.x(turn, box[0], box[2]) + offsetX, x1 = asset.x(turn, box[3], box[5]) + offsetX;
            double z0 = asset.z(turn, box[0], box[2]) + offsetZ, z1 = asset.z(turn, box[3], box[5]) + offsetZ;
            double x = Math.max(0, Math.min(x0, x1)), xMax = Math.min(1, Math.max(x0, x1));
            double y = Math.max(0, box[1] - cell.getY()), yMax = Math.min(1, box[4] - cell.getY());
            double z = Math.max(0, Math.min(z0, z1)), zMax = Math.min(1, Math.max(z0, z1));
            if (x < xMax && y < yMax && z < zMax) shape = Shapes.or(shape, Shapes.box(x, y, z, xMax, yMax, zMax));
        }
        return shape.optimize();
    }

    /** Shared instances supply position and collision independently of their render asset. */
    static final class SharedAsset extends FurnitureBlock {
        SharedAsset(Properties properties, FoundationCatalog.Asset asset) { super(properties, asset); }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(TURN);
        }
    }

}
