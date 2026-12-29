package dev.waterbucket.liminal.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.client.capture.FrameCapture;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import java.io.File;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
    @Inject(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), cancellable = true)
    private static void liminal$capture(File gameDirectory, String filename, RenderTarget target,
                                        Consumer<Component> message, CallbackInfo callback) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.getMainRenderTarget() != target) return;
        var dimension = client.level.dimension();
        if (!dimension.equals(ComplexDimension.KEY) && !dimension.equals(Benchmark.KEY)) return;
        FrameCapture.request(gameDirectory.toPath().resolve(Screenshot.SCREENSHOT_DIR), filename, path -> {
            var link = Component.literal(path.getFileName().toString()).withStyle(ChatFormatting.UNDERLINE)
                    .withStyle(style -> style.withClickEvent(new ClickEvent.OpenFile(path.toFile())));
            message.accept(Component.translatable("screenshot.success", link));
        }, failure -> message.accept(Component.translatable("screenshot.failure", failure.getMessage())));
        callback.cancel();
    }
}
