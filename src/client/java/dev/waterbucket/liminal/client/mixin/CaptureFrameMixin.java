package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.capture.FrameCapture;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class CaptureFrameMixin {
    @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void liminal$drawCaptureFrame(GameRenderer renderer, DeltaTracker delta, boolean renderLevel,
                                           Operation<Void> render) {
        var client = (Minecraft) (Object) this;
        boolean hidden = client.options.hideGui;
        if (FrameCapture.hidesInterface()) client.options.hideGui = true;
        try {
            render.call(renderer, delta, renderLevel);
        } finally {
            client.options.hideGui = hidden;
        }
    }

    @Inject(method = "runTick", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen()V"))
    private void liminal$beforePresentation(boolean renderLevel, CallbackInfo callback) {
        FrameCapture.captureCompletedFrame(Minecraft.getInstance().getMainRenderTarget());
    }
}
