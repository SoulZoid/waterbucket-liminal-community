package dev.waterbucket.liminal.foundation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FurnitureCellBlock extends Block implements EntityBlock {
    FurnitureCellBlock(Properties properties) { super(properties); }

    @Override
    public FurnitureCell newBlockEntity(BlockPos pos, BlockState state) { return new FurnitureCell(pos, state); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getCollisionShape(state, level, pos, context);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof FurnitureCell cell ? cell.collision() : Shapes.empty();
    }

    public VoxelShape opticalShape(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FurnitureCell cell ? cell.optical() : Shapes.empty();
    }

    @Override
    protected void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                        net.minecraft.util.RandomSource random) {
        OfficeDoor.tick(level, pos);
        Drawer.tick(level, pos);
        Interactive.tick(level,pos);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        var start = player.getEyePosition();
        var target = SharedFurniture.target(level, pos, start,
                start.add(player.getLookAngle().scale(player.blockInteractionRange())));
        if (target == null) return InteractionResult.PASS;
        if (target.instance().componentInt("ia_version")==1) {
            if (level instanceof net.minecraft.server.level.ServerLevel server) Interactive.use(server,player,pos);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}
