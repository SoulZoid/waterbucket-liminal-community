package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FoodData.class)
abstract class FoodDataMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void liminal$useExpeditionSurvival(ServerPlayer player, CallbackInfo callback) {
        if (player.serverLevel().dimension().equals(ComplexDimension.KEY)) callback.cancel();
    }
}
