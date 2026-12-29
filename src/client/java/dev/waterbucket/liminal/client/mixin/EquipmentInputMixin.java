package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class EquipmentInputMixin {
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void liminal$equipmentKeys(CallbackInfo callback) {
        Minecraft client = (Minecraft) (Object) this;
        if (!FieldEquipment.active(client) || client.screen != null) return;
        FieldEquipment.interactionKeys(client);
        for (int slot = 0; slot < client.options.keyHotbarSlots.length; slot++) {
            while (client.options.keyHotbarSlots[slot].consumeClick()) {
                if (slot < 3) FieldEquipment.select(slot);
            }
        }
        while (client.options.keySwapOffhand.consumeClick()) {}
        while (client.options.keyDrop.consumeClick()) {}
    }
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void liminal$preventVanillaUse(CallbackInfo callback) {
        if (FieldEquipment.active((Minecraft) (Object) this)) callback.cancel();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void liminal$preventVanillaAttack(CallbackInfoReturnable<Boolean> callback) {
        if (FieldEquipment.active((Minecraft) (Object) this)) callback.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void liminal$preventVanillaMining(boolean held, CallbackInfo callback) {
        if (FieldEquipment.active((Minecraft) (Object) this)) callback.cancel();
    }
}
