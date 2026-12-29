package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.ThermalVision;
import dev.waterbucket.liminal.server.Stalker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
abstract class ThermalLightMixin {
    @Inject(method = "getPackedLightCoords", at = @At("HEAD"), cancellable = true)
    private void liminal$heatSignature(Entity entity, float tick, CallbackInfoReturnable<Integer> result) {
        if (!(entity instanceof AbstractClientPlayer) && !(entity instanceof Stalker)) return;
        var camera = Minecraft.getInstance().getCameraEntity();
        if (camera != null && ThermalVision.active(entity.distanceToSqr(camera))) {
            result.setReturnValue(LightTexture.FULL_BRIGHT);
        }
    }
}
