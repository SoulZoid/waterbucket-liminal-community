package dev.waterbucket.liminal.client.mixin;

import com.mojang.blaze3d.audio.Library;
import dev.waterbucket.liminal.client.audio.AcousticEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Library.class)
abstract class AcousticLibraryMixin {
    @Shadow private long context;

    @Inject(method = "cleanup", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/openal/ALC10;alcDestroyContext(J)V"))
    private void liminal$releaseEffects(CallbackInfo callback) {
        AcousticEffects.release(context);
    }
}
