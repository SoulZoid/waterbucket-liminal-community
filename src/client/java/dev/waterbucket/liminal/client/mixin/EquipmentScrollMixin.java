package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.CarryCamera;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.HandlingAnimation;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import dev.waterbucket.liminal.network.SupplyAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class EquipmentScrollMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void liminal$scrollEquipment(long window, double horizontal, double vertical, CallbackInfo callback) {
        var client = Minecraft.getInstance();
        if (window != client.getWindow().getWindow() || client.player == null) return;
        // Closing Carry clears the screen before the camera and the item finish moving.
        if (CarryCamera.hidesFirstPerson(client)) {
            callback.cancel();
            return;
        }
        if (client.screen != null || !FieldEquipment.active(client)) return;
        callback.cancel();
        int id = client.player.getId();
        var slots = PhysicalClient.slots(id);
        // Cycling a tool is intentional. An empty hand must stay empty after stowing.
        if (HandlingAnimation.active(id) || slots != null && slots[0] < 0) return;
        if (vertical != 0) FieldEquipment.send(vertical > 0 ? SupplyAction.Mode.PREVIOUS : SupplyAction.Mode.NEXT);
    }
}
