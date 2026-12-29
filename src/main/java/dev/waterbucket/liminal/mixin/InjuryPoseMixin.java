package dev.waterbucket.liminal.mixin;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class InjuryPoseMixin {
    @Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
    private void liminal$wounded(CallbackInfo callback) {
        Player player = (Player) (Object) this;
        if (!player.level().dimension().equals(ComplexDimension.KEY) || !player.isAlive()
                || player.isSpectator() || player.isCreative() || player.isPassenger()) return;
        var wound = player.getEffect(MobEffects.SLOWNESS);
        if (wound != null && wound.getAmplifier() == 3) {
            player.setPose(Pose.SWIMMING);
            callback.cancel();
        }
    }
}
