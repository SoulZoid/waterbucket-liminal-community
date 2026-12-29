package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.CarryCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class CarryDamageMixin {
    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void liminal$interruptCarryAfterDamage(ClientboundDamageEventPacket packet, CallbackInfo callback) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && packet.entityId() == client.player.getId()) {
            CarryCamera.damageReceived(client);
        }
    }

    @Inject(method = "handleSetHealth", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;hurtTo(F)V"))
    private void liminal$interruptCarryBeforeHealthLoss(ClientboundSetHealthPacket packet, CallbackInfo callback) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && packet.getHealth() < client.player.getHealth()) {
            CarryCamera.damageReceived(client);
        }
    }
}
