package dev.waterbucket.liminal.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.waterbucket.liminal.client.equipment.Camcorder;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.CarryCamera;
import dev.waterbucket.liminal.client.equipment.FieldGrip;
import dev.waterbucket.liminal.client.equipment.FlashlightGrip;
import dev.waterbucket.liminal.client.equipment.ViewmodelLab;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import dev.waterbucket.liminal.survival.PhysicalKit;
import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.survival.EquipmentModels;
import dev.waterbucket.liminal.survival.EquipmentMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class FirstPersonMixin {
    @Unique private int liminal$shown = -1;
    @Unique private long liminal$transitionAt;
    @Unique private boolean liminal$holstering;
    @Unique private int liminal$lastSpares = -1;
    @Unique private long liminal$reloadAt;
    @Unique private boolean liminal$lastBeam;
    @Unique private dev.waterbucket.liminal.survival.CameraMode liminal$lastSensor;
    @Unique private long liminal$operateAt;
    @Unique private float liminal$motion;
    @Unique private float liminal$inspect;
    @Unique private long liminal$previousFrame;
    @Unique private boolean liminal$wasOptical;
    @Unique private float liminal$stridePhase;
    @Unique private float liminal$wallClearance;
    @Unique private float liminal$crouch;
    @Unique private float liminal$run;
    @Unique private float liminal$aim;
    @Unique private float liminal$transitionFrom;

    @Unique private ItemStack liminal$flashlight;
    @Unique private ItemStack liminal$camera;
    @Unique private ItemStack liminal$cameraLeft;
    @Unique private ItemStack liminal$lcd;
    @Unique private ItemStack liminal$lcdLeft;

    @Shadow public abstract void renderItem(LivingEntity player, ItemStack stack, ItemDisplayContext display,
                                            PoseStack poses, MultiBufferSource buffers, int light);

    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void liminal$renderEquipment(float partialTick, PoseStack poses, MultiBufferSource.BufferSource buffers,
                                          LocalPlayer player, int light, CallbackInfo callback) {
        var client = Minecraft.getInstance();
        var status = Atmosphere.status();
        var lab = ViewmodelLab.sample();
        if (CarryCamera.hidesFirstPerson(client)) {
            callback.cancel();
            return;
        }
        if (lab == null && (!FieldEquipment.active(client) || status.depth() < 0 || status.dead())) {
            liminal$shown = -1;
            liminal$lastSpares = -1;
            liminal$holstering = false;
            liminal$reloadAt = 0;
            liminal$operateAt = 0;
            liminal$motion = 0;
            liminal$inspect = 0;
            liminal$previousFrame = 0;
            liminal$wasOptical = false;
            liminal$stridePhase = 0;
            liminal$wallClearance = 0;
            liminal$crouch = 0;
            liminal$run = 0;
            liminal$aim = 0;
            return;
        }
        callback.cancel();
        if (lab != null && lab.slot() == -2) return;
        if (lab == null && status.selectedSlot() == 1 && Camcorder.hidesHands(client)) {
            liminal$shown = 1;
            liminal$holstering = false;
            liminal$wasOptical = true;
            return;
        }

        int[] slots = lab == null ? PhysicalClient.slots(player.getId()) : null;
        if (slots != null && slots[PhysicalKit.LEFT] == PhysicalKit.FLASHLIGHT) {
            liminal$leftLight(poses, buffers, player, light, status.beam());
            buffers.endBatch();
        }
        long now = System.nanoTime();
        long elapsed = liminal$previousFrame == 0 ? 0 : now - liminal$previousFrame;
        liminal$previousFrame = now;
        int desired = status.selectedSlot();
        if (lab == null && (desired < 0 || (desired > 3 && desired != dev.waterbucket.liminal.survival.PhysicalKit.RADIO))) {
            liminal$shown = -1;
            return;
        }
        if (liminal$wasOptical && desired != 1) liminal$shown = -1;
        liminal$wasOptical = false;
        if (liminal$shown < 0) {
            liminal$shown = desired;
            liminal$transitionAt = now;
            liminal$transitionFrom = 1;
            liminal$lastBeam = status.beam();
            liminal$lastSensor = status.cameraMode();
        } else if (liminal$holstering && now - liminal$transitionAt >= EquipmentMotion.HOLSTER) {
            liminal$shown = desired;
            liminal$holstering = false;
            liminal$transitionAt = now;
            liminal$transitionFrom = 1;
        } else if ((liminal$shown != desired) != liminal$holstering) {
            liminal$transitionFrom = liminal$lowered(now);
            liminal$holstering = !liminal$holstering;
            liminal$transitionAt = now;
        }
        if (liminal$lastSpares > status.spares()) liminal$reloadAt = now;
        if (liminal$lastBeam != status.beam() || liminal$lastSensor != status.cameraMode()) liminal$operateAt = now;
        liminal$lastSpares = status.spares();
        liminal$lastBeam = status.beam();
        liminal$lastSensor = status.cameraMode();

        int slot = lab == null ? liminal$shown : lab.slot();
        float lowered = lab == null ? liminal$lowered(now) : 0;
        float reload = slot == 0 && liminal$reloadAt != 0 ? Mth.clamp((now - liminal$reloadAt) / 580_000_000f, 0, 1) : 1;
        boolean swappingCell = lab == null && reload > .28f && reload < .69f;
        float handling = reload == 1 ? 0 : Mth.sin(reload * Mth.PI);
        float operate = liminal$operateAt == 0 ? 0 : EquipmentMotion.touch(now - liminal$operateAt);
        ItemStack item = slot < 0 ? ItemStack.EMPTY : swappingCell ? EquipmentModels.cell() : EquipmentModels.stack(slot, status.aid());
        if (item.isEmpty()) return;
        var grip = swappingCell ? FieldGrip.Pose.CELL : switch (slot) {
            case 0 -> FieldGrip.Pose.LIGHT;
            case 1 -> FieldGrip.Pose.CAMERA;
            case 3 -> FieldGrip.Pose.CELL;
            default -> FieldGrip.Pose.DRESSING;
        };
        boolean camera = grip == FieldGrip.Pose.CAMERA;
        boolean torch = grip == FieldGrip.Pose.LIGHT;
        HumanoidArm arm = slots == null ? player.getMainArm() : HumanoidArm.RIGHT;
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        boolean moving = lab == null && client.options.bobView().get() && Atmosphere.settings().equipmentMotion();
        float pace = moving ? Math.min(1, (float) player.getDeltaMovement().horizontalDistance() * 7) : 0;
        liminal$motion = EquipmentMotion.settle(liminal$motion, pace, elapsed);
        liminal$inspect = EquipmentMotion.settle(liminal$inspect, FieldEquipment.inspecting(client) ? 1 : 0, elapsed);
        float inspect = lab == null ? liminal$inspect : 0;
        liminal$crouch = EquipmentMotion.settle(liminal$crouch, player.isCrouching() ? 1 : 0, elapsed);
        liminal$run = EquipmentMotion.settle(liminal$run, player.isSprinting() && moving ? pace : 0, elapsed);
        liminal$aim = EquipmentMotion.settle(liminal$aim, status.beam() && slot == 0 ? 1 : 0, elapsed);
        float sprint = liminal$run;
        float time = player.tickCount + partialTick;
        liminal$stridePhase = (liminal$stridePhase + Math.min(.075f, elapsed / 1_000_000_000f)
                * (6.8f + sprint * 2.4f)) % Mth.TWO_PI;
        float stride = Mth.sin(liminal$stridePhase) * liminal$motion;
        float clearance = 0;
        if (lab == null && client.hitResult != null && client.hitResult.getType() == HitResult.Type.BLOCK) {
            double distance = Math.sqrt(client.hitResult.getLocation().distanceToSqr(
                    player.getX(), player.getEyeY(), player.getZ()));
            clearance = (float) Math.clamp((1.15 - distance) / .8, 0, 1);
        }
        liminal$wallClearance = EquipmentMotion.settle(liminal$wallClearance, clearance, elapsed);
        float breath = lab == null && Atmosphere.settings().equipmentMotion() ? Mth.sin(time * .095f) * .006f : 0;
        float raised = camera ? (lab == null ? Camcorder.lift(client) : lab.lift()) : 0;
        float aim = torch ? (lab == null ? liminal$aim : lab.lift()) : 0;
        float carry = torch && lab != null ? lab.carry() : 0;

        var handSpace = torch && lab == null && status.beam()
                ? new org.joml.Matrix4f(poses.last().pose()).invert() : null;
        long submitAt = lab == null ? 0 : System.nanoTime();
        poses.pushPose();
        try {
            float x = camera ? Mth.lerp(raised, .34f, .035f) : torch ? .375f - aim * .038f : .31f;
            float y = camera ? Mth.lerp(raised, -.39f, -.11f) : torch ? -.324f + aim * .047f : -.345f;
            if (torch && carry < 0) {
                x += .045f;
                y -= .083f;
            } else if (torch && carry > 0) {
                x -= .055f;
                y += .045f;
            }
            if (lab != null && (lab.yaw() != 0 || lab.pitch() != 0)) {
                x = .11f;
                y = -.19f;
            }
            float stability = 1 - .82f * Math.max(raised, aim);
            float obstruction = liminal$wallClearance * (1 - raised);
            poses.translate(side * (x + (.013 * stride + .032 * sprint) * stability - inspect * .10f),
                    y - lowered * .38f - handling * .075f + inspect * .10f - obstruction * .10f
                            + (breath + .013 * stride - .045 * sprint + .035 * liminal$crouch) * stability,
                    -.79f + .18f * raised + .13f * obstruction + (carry > 0 ? .14f : 0));
            poses.mulPose(Axis.ZP.rotationDegrees(side * ((2 + stride * 1.8f + sprint * 4) * stability)));
            poses.mulPose(Axis.XP.rotationDegrees((camera ? 8 * (1 - raised) : torch ? 5 * (1 - aim) - 4 * carry : 11)
                    + lowered * 28 + handling * 18 + (sprint * 9 * stability - inspect * 17 + obstruction * 14) * (1 - aim)));
            poses.mulPose(Axis.YP.rotationDegrees(side * ((camera ? 21 * (1 - raised) : torch ? 8 * (1 - aim) + 3 * carry : 5)
                    + inspect * 36 * (1 - aim))));
            if (lab != null) {
                poses.mulPose(Axis.YP.rotationDegrees(lab.yaw()));
                poses.mulPose(Axis.XP.rotationDegrees(lab.pitch()));
            }
            boolean inspectionAngle = lab != null && (lab.yaw() != 0 || lab.pitch() != 0);
            float handScale = inspectionAngle ? .76f : .47f;
            float scale = torch && !inspectionAngle ? .40f : handScale;
            poses.scale(scale, scale, scale);
            if (handSpace != null) {
                FlashlightLight.alignHand(poses, handSpace);
            }

            if (torch || camera) {
                liminal$loadModels();
                item = torch ? liminal$flashlight : side == 1 ? liminal$camera : liminal$cameraLeft;
            }
            if (!item.isEmpty()) renderItem(player, item, ItemDisplayContext.FIXED, poses, buffers, light);
            if (camera) {
                poses.pushPose();
                try {
                    double hingeX = side * -2.83 / 16;
                    double hingeZ = -2.75 / 16;
                    poses.translate(hingeX, 0, hingeZ);
                    poses.mulPose(Axis.YP.rotationDegrees(side * -85 * raised));
                    poses.translate(-hingeX, 0, -hingeZ);
                    renderItem(player, side == 1 ? liminal$lcd : liminal$lcdLeft,
                            ItemDisplayContext.FIXED, poses, buffers, light);
                } finally {
                    poses.popPose();
                }
            }

            if (torch) {
                liminal$grip(poses, buffers, player, light, arm, handScale, scale);
            } else {
                if (camera) {
                    poses.translate(side * .313, -.009, .181);
                    poses.mulPose(Axis.ZP.rotationDegrees(side * -76));
                    poses.mulPose(Axis.YP.rotationDegrees(side * 34));
                } else {
                    poses.translate(side * .04, -.14, .09);
                }
                FieldGrip.render(poses, buffers, player, light, arm, grip, operate);
            }
        } finally {
            poses.popPose();
        }
        buffers.endBatch();
        if (lab != null) ViewmodelLab.measure(submitAt - now, System.nanoTime() - submitAt);
    }

    @Unique
    private void liminal$loadModels() {
        if (liminal$flashlight == null) {
            liminal$flashlight = liminal$model(EquipmentModels.stack(0, 0), "field_flashlight_hand");
            liminal$camera = liminal$model(EquipmentModels.stack(1, 0), "field_camera_hand");
            liminal$cameraLeft = liminal$model(EquipmentModels.stack(1, 0), "field_camera_left_hand");
            liminal$lcd = liminal$model(EquipmentModels.stack(1, 0), "field_camera_lcd_hand");
            liminal$lcdLeft = liminal$model(EquipmentModels.stack(1, 0), "field_camera_lcd_left_hand");
        }
    }

    @Unique
    private void liminal$leftLight(PoseStack poses, MultiBufferSource buffers, LocalPlayer player, int light, boolean on) {
        liminal$loadModels();
        var handSpace = on ? new org.joml.Matrix4f(poses.last().pose()).invert() : null;
        poses.pushPose();
        try {
            poses.translate(-.337, on ? -.277 : -.36, -.79);
            poses.scale(.4f, .4f, .4f);
            if (on) FlashlightLight.alignHand(poses, handSpace);
            else poses.mulPose(Axis.YP.rotationDegrees(-8));
            renderItem(player, liminal$flashlight, ItemDisplayContext.FIXED, poses, buffers, light);
            liminal$grip(poses, buffers, player, light, HumanoidArm.LEFT, .47f, .4f);
        } finally {
            poses.popPose();
        }
    }

    @Unique
    private static void liminal$grip(PoseStack poses, MultiBufferSource buffers, LocalPlayer player, int light,
                                     HumanoidArm arm, float handScale, float scale) {
        // Resize the arm around its contact point under the barrel.
        double gripY = -1.54 / 16;
        double gripZ = .6 / 16;
        float gripScale = handScale / scale;
        poses.translate(0, gripY, gripZ);
        poses.scale(gripScale, gripScale, gripScale);
        poses.translate(0, -gripY, -gripZ);
        FlashlightGrip.render(poses, buffers, player, light, arm);
    }

    @Unique
    private static ItemStack liminal$model(ItemStack base, String model) {
        ItemStack stack = base.copy();
        stack.set(DataComponents.ITEM_MODEL, ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", model));
        return stack;
    }

    @Unique
    private float liminal$lowered(long now) {
        float endpoint = liminal$holstering ? 1 : 0;
        long duration = liminal$holstering ? EquipmentMotion.HOLSTER : EquipmentMotion.DRAW;
        return Mth.lerp(EquipmentMotion.ease((float) (now - liminal$transitionAt) / duration),
                liminal$transitionFrom, endpoint);
    }
}
