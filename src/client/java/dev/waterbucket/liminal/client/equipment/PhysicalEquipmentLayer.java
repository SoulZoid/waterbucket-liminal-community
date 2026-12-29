package dev.waterbucket.liminal.client.equipment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.waterbucket.liminal.survival.EquipmentModels;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;

/** Waist and shoulder anchors use torso pixels. Vanilla arm layers handle slim and standard grips. */
public final class PhysicalEquipmentLayer extends RenderLayer<PlayerRenderState, PlayerModel> {
    @FunctionalInterface
    public interface Projection {
        void capture(int entityId, int slot, Matrix4fc modelView);
    }

    private static Projection projection;

    /** Called with scratch matrices valid only during capture. */
    public static void setProjection(Projection capture) {
        projection = capture;
    }

    private record Mount(float x, float y, float z, float scale, Quaternionf rotation) {
        static Mount of(int slot, int type, float x, float y, float z, float size, float pitch, float yaw, float roll) {
            // Re-read on renderer creation (F3+T). Units are torso pixels and degrees.
            String override = System.getProperty("waterbucket_liminal.mount." + slot + "." + type);
            if (override != null) {
                String[] values = override.split(",");
                if (values.length == 7) {
                    x = Float.parseFloat(values[0]);
                    y = Float.parseFloat(values[1]);
                    z = Float.parseFloat(values[2]);
                    size = Float.parseFloat(values[3]);
                    pitch = Float.parseFloat(values[4]);
                    yaw = Float.parseFloat(values[5]);
                    roll = Float.parseFloat(values[6]);
                }
            }
            Quaternionf orientation = Axis.XP.rotationDegrees(pitch)
                    .mul(Axis.YP.rotationDegrees(yaw)).mul(Axis.ZP.rotationDegrees(roll));
            return new Mount(x / 16, y / 16, z / 16, size, orientation);
        }
    }

    private static final boolean PROFILE = System.getProperty("waterbucket_liminal.physical_tour") != null;
    private static int draws;
    private static long elapsed;
    private final Mount[][] mounts = new Mount[6][6];
    private final ItemStackRenderState model = new ItemStackRenderState();

    private PhysicalEquipmentLayer(PlayerRenderer parent) {
        super(parent);
        for (int slot = 2; slot <= 3; slot++) {
            float x = slot == 2 ? 2.4f : -2.4f;
            mounts[slot][0] = Mount.of(slot, 0, x, 11, -3.1f, .40f, 90, 0, 0);
            mounts[slot][1] = Mount.of(slot, 1, x, 11, -3.6f, .32f, 90, 0, 0);
            mounts[slot][2] = Mount.of(slot, 2, x, 10.6f, -3.2f, .36f, 90, 0, 0);
            mounts[slot][5] = Mount.of(slot, 5, x, 10.2f, -3.1f, .36f, 180, 0, 0);
            mounts[slot][3] = Mount.of(slot, 3, x, 10.6f, -3.1f, .36f, 90, 0, 0);
        }
        mounts[4][0] = Mount.of(4, 0, 2.6f, 4, -3.3f, .44f, 90, 0, 0);
        mounts[4][1] = Mount.of(4, 1, 2.2f, 4, -4.0f, .46f, 90, 0, 0);
        mounts[5][4] = Mount.of(5, 4, 0, 5.6f, 4.7f, 1, 180, 0, 0);
    }

    public static void register() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof PlayerRenderer player) helper.register(new PhysicalEquipmentLayer(player));
        });
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, PlayerRenderState state,
                       float yaw, float pitch) {
        if (state.isInvisible || state.isSpectator) return;
        int[] slots = PhysicalClient.slots(state.id);
        if (slots == null) return;
        long start = PROFILE ? System.nanoTime() : 0;
        var client = Minecraft.getInstance();
        var resolver = client.getItemModelResolver();
        boolean capture = projection != null && client.screen instanceof PhysicalScreen
                && client.player != null && state.id == client.player.getId();
        if (capture) {
            captureHand(pose, state.id, 0, HumanoidArm.RIGHT);
            captureHand(pose, state.id, 1, HumanoidArm.LEFT);
        }
        var handling = HandlingAnimation.pose(state.id);
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        for (int slot = 2; slot <= 5; slot++) {
            int type = slots[slot];
            Mount mount = type < 0 || type >= mounts[slot].length ? null : mounts[slot][type];
            if (capture) {
                Mount anchor = mount;
                if (anchor == null) anchor = mounts[slot][slot == 5 ? 4 : 0];
                pose.pushPose();
                pose.translate(anchor.x, anchor.y, anchor.z);
                projection.capture(state.id, slot, pose.last().pose());
                pose.popPose();
            }
            if (mount == null || handling != null && handling.concealedSlot() == slot) continue;
            resolver.updateForTopItem(model, EquipmentModels.physical(type), ItemDisplayContext.NONE,
                    client.level, null, state.id);
            pose.pushPose();
            pose.translate(mount.x, mount.y, mount.z);
            pose.mulPose(mount.rotation);
            pose.scale(mount.scale, mount.scale, mount.scale);
            model.render(pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        pose.popPose();
        if (PROFILE) {
            elapsed += System.nanoTime() - start;
            if (++draws % 100 == 0) System.out.println("EQUIPMENT_LAYER draws=" + draws + " cpuNanos=" + elapsed);
        }
    }

    private void captureHand(PoseStack pose, int entity, int slot, HumanoidArm arm) {
        pose.pushPose();
        getParentModel().translateToHand(arm, pose);
        pose.translate(0, .55, 0);
        projection.capture(entity, slot, pose.last().pose());
        pose.popPose();
    }
}
