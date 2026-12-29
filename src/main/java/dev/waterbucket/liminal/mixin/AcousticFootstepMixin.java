package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class AcousticFootstepMixin {
    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void liminal$serverOwnedFootsteps(BlockPos pos, BlockState state, CallbackInfo callback) {
        if (liminal$usesAcousticFootfalls()) callback.cancel();
    }

    @Inject(method = "playSwimSound", at = @At("HEAD"), cancellable = true)
    private void liminal$serverOwnedWaterMovement(float volume, CallbackInfo callback) {
        if (liminal$usesAcousticFootfalls()) callback.cancel();
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean liminal$usesAcousticFootfalls() {
        return (Object) this instanceof Player player && !player.isCreative()
                && player.level().dimension().equals(ComplexDimension.KEY);
    }
}
