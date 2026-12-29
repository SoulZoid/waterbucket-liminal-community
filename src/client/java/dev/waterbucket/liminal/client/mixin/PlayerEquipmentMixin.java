package dev.waterbucket.liminal.client.mixin;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.HandlingAnimation;
import dev.waterbucket.liminal.client.equipment.ThermalVision;
import dev.waterbucket.liminal.survival.EquipmentModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.resources.ResourceLocation;

@Mixin(PlayerRenderer.class)
abstract class PlayerEquipmentMixin {
    @Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"), cancellable = true)
    private void liminal$showHeat(PlayerRenderState state, CallbackInfoReturnable<ResourceLocation> result) {
        if (ThermalVision.active(state.distanceToCameraSq)) result.setReturnValue(ThermalVision.Signature.HUMAN.texture());
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;F)V",
            at = @At("TAIL"))
    private void liminal$showEquipment(AbstractClientPlayer player, PlayerRenderState state, float tick, CallbackInfo callback) {
        int[] slots = PhysicalClient.slots(player.getId());
        if (slots != null) {
            var resolver = Minecraft.getInstance().getItemModelResolver();
            var pose = HandlingAnimation.pose(player.getId());
            int right = slots[0];
            int left = slots[1];
            if (pose != null && pose.item() >= 0) {
                if (pose.concealedSlot() == 0) right = -1;
                if (pose.concealedSlot() == 1) left = -1;
                if (pose.itemArm() == HumanoidArm.RIGHT) right = pose.item();
                else left = pose.item();
            }
            resolver.updateForLiving(state.rightHandItem, EquipmentModels.physical(right),
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
            resolver.updateForLiving(state.leftHandItem, EquipmentModels.physical(left),
                    ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
            if (right >= 0) state.rightArmPose = HumanoidModel.ArmPose.ITEM;
            if (left >= 0) state.leftArmPose = HumanoidModel.ArmPose.ITEM;
            return;
        }
        int slot = FieldEquipment.visibleSlot(player);
        if (slot < 0) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        var display = right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        Minecraft.getInstance().getItemModelResolver().updateForLiving(state.getMainHandItem(),
                EquipmentModels.stack(slot, 1), display, player);
    }
}
