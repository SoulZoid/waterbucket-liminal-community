package dev.waterbucket.liminal.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import dev.waterbucket.liminal.client.audio.AcousticPlayback;
import dev.waterbucket.liminal.client.audio.FilteredChannel;
import java.util.function.Consumer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SoundEngine.class)
abstract class AcousticSoundEngineMixin {
    @Redirect(method = "play", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/ChannelAccess$ChannelHandle;execute(Ljava/util/function/Consumer;)V"))
    private void liminal$attachAcousticFilter(ChannelAccess.ChannelHandle handle, Consumer<Channel> setup,
                                              SoundInstance sound) {
        if (!(sound instanceof AcousticPlayback.Cue cue)) {
            handle.execute(setup);
            return;
        }
        handle.execute(channel -> {
            setup.accept(channel);
            ((FilteredChannel) channel).liminal$applyAcoustics(cue.brightness(), cue.decay());
        });
    }
}
