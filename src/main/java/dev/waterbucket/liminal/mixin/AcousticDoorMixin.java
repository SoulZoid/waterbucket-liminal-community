package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.audio.NoiseHistory;
import dev.waterbucket.liminal.server.LiminalServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class AcousticDoorMixin {
    @Inject(method = "playSeededSound(Lnet/minecraft/world/entity/Entity;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            at = @At("HEAD"), cancellable = true)
    private void liminal$propagateDoor(Entity excluded, double x, double y, double z, Holder<SoundEvent> sound,
                                       SoundSource source, float gain, float pitch, long seed, CallbackInfo callback) {
        if (source != SoundSource.BLOCKS || !sound.value().location().getPath().contains("door.")) return;
        if (LiminalServer.machinery((ServerLevel) (Object) this, BlockPos.containing(x, y, z),
                sound.value(), NoiseHistory.Category.DOOR, gain, pitch)) callback.cancel();
    }
}
