package dev.waterbucket.liminal.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.waterbucket.liminal.client.equipment.HandlingAnimation;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import dev.waterbucket.liminal.survival.PhysicalKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class FlashlightHandMixin {
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"))
    private void liminal$aimLight(ArmedEntityRenderState state, ItemStackRenderState item, HumanoidArm arm,
                                  PoseStack poses, MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!(state instanceof PlayerRenderState player) || !FlashlightLight.physicalBeam()) return;
        var local = Minecraft.getInstance().player;
        if (local == null || player.id != local.getId() || HandlingAnimation.active(player.id)) return;
        int[] slots = PhysicalClient.slots(player.id);
        if (slots == null ? arm != local.getMainArm() : slots[arm == HumanoidArm.RIGHT ? PhysicalKit.RIGHT : PhysicalKit.LEFT] != PhysicalKit.FLASHLIGHT) return;
        FlashlightLight.alignDetached(poses);
    }
}
