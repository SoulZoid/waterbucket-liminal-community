package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class FlashlightBlockUpdatesMixin {
    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void liminal$invalidateFlashlight(BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci) {
        if (oldState != newState
                || newState.getBlock() instanceof dev.waterbucket.liminal.foundation.FurnitureCellBlock) {
            FlashlightLight.blockChanged((ClientLevel) (Object) this, pos);
        }
    }
}
