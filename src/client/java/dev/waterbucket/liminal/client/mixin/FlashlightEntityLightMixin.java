package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import dev.waterbucket.liminal.server.Stalker;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
abstract class FlashlightEntityLightMixin {
    @Inject(method = "getPackedLightCoords", at = @At("RETURN"), cancellable = true)
    private void liminal$lightCharacters(Entity entity, float partialTick, CallbackInfoReturnable<Integer> callback) {
        if (!FlashlightLight.physicalBeam() || !(entity instanceof Player || entity instanceof Stalker)) return;
        var center = entity.getPosition(partialTick).add(0, entity.getBbHeight() * .62, 0);
        double energy = FlashlightLight.sample(center);
        double bodyRange = 1 + FlashlightLight.eye().distanceToSqr(center) * .0026;
        int beamLight = (int) Math.round(Math.min(14, energy * 24 / bodyRange));
        int current = callback.getReturnValue();
        if (beamLight > LightTexture.block(current)) {
            callback.setReturnValue(LightTexture.pack(beamLight, LightTexture.sky(current)));
        }
    }
}
