package dev.waterbucket.liminal.client.rendering;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.waterbucket.liminal.optics.FlashlightOptics;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Head-local reflective patches. Species supply the head pose and the reflected intensity. */
public final class EyeshineLayer<S extends LivingEntityRenderState, M extends EntityModel<S>> extends RenderLayer<S, M> {
    private static final RenderType REFLECTION = RenderType.entityTranslucentEmissive(
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));

    public interface Placement<S, M> {
        void toEyes(PoseStack pose, M model);
        float intensity(S state, int eye);
    }

    private final FlashlightOptics.Eyes profile;
    private final Placement<S, M> placement;

    public EyeshineLayer(RenderLayerParent<S, M> parent, FlashlightOptics.Eyes profile, Placement<S, M> placement) {
        super(parent);
        this.profile = profile;
        this.placement = placement;
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int packedLight, S state, float yaw, float pitch) {
        if (state.isInvisible) return;
        float left = placement.intensity(state, 0), right = placement.intensity(state, 1);
        if (Math.max(left, right) <= .007f) return;
        poses.pushPose();
        try {
            placement.toEyes(poses, getParentModel());
            // Preserve two visible samples when a distant eye would rasterize below one pixel.
            float distant = (float) Math.clamp((Math.sqrt(state.distanceToCameraSq) - 10) / 15, 0, 1);
            float footprint = 1 + 1.35f * distant;
            float spacing = .92f * (1 + .24f * distant);
            eye(poses, buffers, -spacing, footprint, left);
            eye(poses, buffers, spacing, footprint, right);
        } finally {
            poses.popPose();
        }
    }

    private void eye(PoseStack poses, MultiBufferSource buffers, float x, float footprint, float reflection) {
        int alpha = Math.round(255 * Math.clamp(reflection, 0, .78f));
        if (alpha < 2) return;
        var consumer = buffers.getBuffer(REFLECTION);
        var pose = poses.last();
        int color = alpha << 24 | profile.rgb();
        for (int vertex = 0; vertex < 4; vertex++) {
            float u = vertex < 2 ? 0 : 1;
            float v = vertex == 0 || vertex == 3 ? 1 : 0;
            consumer.addVertex(pose, (x + (u - .5f) * .76f * footprint) / 16, (-3.76f + (v - .5f) * .50f * footprint) / 16, -4.38f / 16)
                    .setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, -1);
        }
    }
}
