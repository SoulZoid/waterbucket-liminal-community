package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.survival.EquipmentModels;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
abstract class GroundEquipmentMixin {
    // Keep vanilla terrain physics and model bounds, freeze the visual bob at its lowest point.
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL"))
    private void liminal$rest(ItemEntity item, ItemEntityRenderState state, float tick, CallbackInfo callback) {
        if (EquipmentModels.isEquipment(item.getItem())) {
            state.ageInTicks = 0;
            state.bobOffset = -(float) Math.PI / 2;
        }
    }
}
