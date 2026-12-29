package dev.waterbucket.liminal.audio;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

/** Distance-based cadence driven by accepted server movement. */
public final class Footfalls {
    public record Step(NoiseHistory.Category category, SoundEvent sound, float intensity, float pitch) {}

    private final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create();
    private Vec3 last;
    private boolean grounded;
    private double stride;
    private double airborneDrop;
    private double lastY;

    public Step sample(ServerPlayer player) {
        Vec3 position = player.position();
        Vec3 delta = last == null ? Vec3.ZERO : position.subtract(last);
        last = position;
        boolean water = player.isInWater();
        boolean ground = player.onGround();
        boolean land = ground && !grounded && airborneDrop >= .75;
        double impact = airborneDrop;
        if (ground || delta.lengthSqr() > 16) airborneDrop = 0;
        else airborneDrop += Math.max(0, lastY - position.y);
        lastY = position.y;
        grounded = ground;
        if (delta.lengthSqr() > 16 || player.isPassenger() || player.isSpectator()) {
            stride = 0;
            return null;
        }
        if (!ground && !water) return null;
        boolean sprint = player.isSprinting();
        boolean sneak = player.isCrouching();
        stride += delta.horizontalDistance();
        double spacing = water ? 1.3 : sprint ? 1.24 : .86;
        if (!land && stride < spacing) return null;
        stride = 0;
        var block = player.level().getBlockState(player.getOnPos());
        var surface = block.getSoundType();
        if (block.is(LiminalBlocks.state(Surface.CERAMIC_FLOOR).getBlock())
                || block.is(LiminalBlocks.state(Surface.CERAMIC_WALL).getBlock())) surface = SoundType.CALCITE;
        if (block.is(LiminalBlocks.state(Surface.INDUSTRIAL_STEEL).getBlock())) surface = SoundType.METAL;
        float speed = (float) Math.min(1.25, .78 + delta.horizontalDistance() * 1.65);
        float variation = .91f + random.nextFloat() * .18f;
        if (water) return new Step(NoiseHistory.Category.WATER, SoundEvents.GENERIC_SWIM, .35f * speed, variation);
        if (land) return new Step(NoiseHistory.Category.LANDING, surface.getFallSound(),
                (float) Math.clamp(.42 + impact * .16, .5, 1.05), variation * .91f);
        return new Step(sprint ? NoiseHistory.Category.SPRINT : NoiseHistory.Category.FOOTSTEP,
                surface.getStepSound(), speed * (sprint ? .68f : sneak ? .15f : .40f)
                        * (surface == SoundType.WOOL ? .78f : 1), variation);
    }
}
