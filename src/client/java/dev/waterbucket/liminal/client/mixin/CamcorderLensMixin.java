package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.Camcorder;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class CamcorderLensMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void liminal$lookThroughLens(Camera camera, float tick, boolean worldFov,
                                         CallbackInfoReturnable<Float> callback) {
        if (!worldFov) return;
        var client = Minecraft.getInstance();
        if (!camera.isDetached() && client.options.fov().get() == 70
                && dev.waterbucket.liminal.client.rendering.Atmosphere.inComplex()) {
            callback.setReturnValue(callback.getReturnValue() - 5);
        }
        float zoom = Camcorder.lensZoom(Minecraft.getInstance());
        if (zoom <= 1) return;
        double halfAngle = Math.toRadians(callback.getReturnValue() * .5);
        callback.setReturnValue((float) Math.toDegrees(2 * Math.atan(Math.tan(halfAngle) / zoom)));
    }
}
