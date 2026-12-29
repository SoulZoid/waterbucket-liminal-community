package dev.waterbucket.liminal.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import dev.waterbucket.liminal.client.audio.FilteredChannel;
import dev.waterbucket.liminal.client.audio.AcousticEffects;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.EXTEfx;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
abstract class AcousticChannelMixin implements FilteredChannel {
    @Shadow @Final private int source;
    @Unique private int liminal$filter;

    @Override
    public void liminal$applyAcoustics(float brightness, float decay) {
        long context = AcousticEffects.supportedContext();
        if (context == 0) return;
        if (decay > 0) AcousticEffects.reverb(context, source, decay);
        if (brightness > .98f || liminal$filter != 0) return;
        liminal$filter = EXTEfx.alGenFilters();
        if (liminal$filter == 0) return;
        EXTEfx.alFilteri(liminal$filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        EXTEfx.alFilterf(liminal$filter, EXTEfx.AL_LOWPASS_GAIN, 1);
        EXTEfx.alFilterf(liminal$filter, EXTEfx.AL_LOWPASS_GAINHF, Math.clamp(brightness, .025f, 1));
        AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, liminal$filter);
    }

    @Inject(method = "destroy", at = @At("RETURN"))
    private void liminal$releaseFilter(CallbackInfo callback) {
        if (liminal$filter == 0) return;
        EXTEfx.alDeleteFilters(liminal$filter);
        liminal$filter = 0;
    }
}
