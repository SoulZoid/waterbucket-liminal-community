package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
abstract class ExpeditionPickupMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void liminal$keepVanillaItemsOutOfTheFieldKit(Player player, CallbackInfo callback) {
        if (player.level().dimension().equals(ComplexDimension.KEY) && !player.isCreative()) callback.cancel();
    }
}
