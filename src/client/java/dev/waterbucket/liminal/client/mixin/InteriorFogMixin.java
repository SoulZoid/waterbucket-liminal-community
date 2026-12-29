package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.benchmark.BenchAtmosphere;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
abstract class InteriorFogMixin {
    @Inject(method = "setupFog", at = @At("RETURN"), cancellable = true)
    private static void liminal$addAtmosphere(Camera camera, FogRenderer.FogMode mode, Vector4f color,
                                            float distance, boolean foggy, float partialTick,
                                            CallbackInfoReturnable<FogParameters> callback) {
        if (mode != FogRenderer.FogMode.FOG_TERRAIN || camera.getFluidInCamera() != FogType.NONE
                || !Atmosphere.settings().fog()) return;

        var vanilla = callback.getReturnValue();
        if (BenchAtmosphere.active()) {
            callback.setReturnValue(BenchAtmosphere.apply(camera.getPosition().z, vanilla));
            return;
        }
        if (!Atmosphere.inComplex()) return;
        var room = BenchAtmosphere.expedition(camera.getPosition().x, camera.getPosition().z, vanilla);
        if (room != null) {
            callback.setReturnValue(room);
            return;
        }
        float end = Math.min(Atmosphere.fogDistance(), vanilla.end());
        float start = Math.min(end * .43f, vanilla.start());
        if (start < 0) return; // Preserve vanilla forced status-effect fog.
        callback.setReturnValue(new FogParameters(start, end, vanilla.shape(),
                Atmosphere.fogRed(), Atmosphere.fogGreen(), Atmosphere.fogBlue(), vanilla.alpha()));
    }
}
