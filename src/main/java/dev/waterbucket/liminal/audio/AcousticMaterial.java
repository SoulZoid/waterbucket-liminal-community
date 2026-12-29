package dev.waterbucket.liminal.audio;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public enum AcousticMaterial {
    OPEN(1, 1), FURNITURE(.79, .74), WOOD(.55, .46), GLASS(.61, .69),
    METAL(.24, .23), MASONRY(.11, .14), UNLOADED(0, 0);

    public final double gain;
    public final double brightness;

    AcousticMaterial(double gain, double brightness) {
        this.gain = gain;
        this.brightness = brightness;
    }

    public static AcousticMaterial barrier(BlockState state) {
        if (state.isAir()) return OPEN;
        if (state.getBlock() instanceof DoorBlock) {
            if (state.getValue(BlockStateProperties.OPEN)) return OPEN;
            return state.is(Blocks.IRON_DOOR) ? METAL : WOOD;
        }
        var sound = state.getSoundType();
        if (sound == SoundType.GLASS || state.is(LiminalBlocks.state(Surface.GLASS_PARTITION).getBlock())) return GLASS;
        if (sound == SoundType.METAL || sound == SoundType.IRON
                || state.is(LiminalBlocks.state(Surface.INDUSTRIAL_STEEL).getBlock())) return METAL;
        if (sound == SoundType.WOOD) return WOOD;
        if (sound == SoundType.WOOL || !state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,
                net.minecraft.core.BlockPos.ZERO)) return FURNITURE;
        return MASONRY;
    }
}
