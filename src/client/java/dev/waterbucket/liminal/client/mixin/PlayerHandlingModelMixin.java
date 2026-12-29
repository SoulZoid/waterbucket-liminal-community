package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.HandlingAnimation;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class PlayerHandlingModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;)V", at = @At("TAIL"))
    private void liminal$handlingPose(PlayerRenderState state, CallbackInfo callback) {
        if (state.isInvisible || state.isSpectator) return;
        var pose = HandlingAnimation.pose(state.id);
        if (pose == null) return;
        var model = (PlayerModel) (Object) this;
        boolean right = pose.arm() == HumanoidArm.RIGHT;
        var arm = right ? model.rightArm : model.leftArm;
        pose.apply(arm);
        // Sleeves are children of the arms in 1.21.5 and already inherit the handling transform.
        var other = right ? model.leftArm : model.rightArm;
        if (pose.usesReceivingHand()) {
            pose.receiveWith(other);
        } else {
            int[] slots = PhysicalClient.slots(state.id);
            if (!pose.supportsWithOtherHand() || slots == null || slots[right ? 1 : 0] >= 0) return;
            pose.support(other);
        }
    }
}
