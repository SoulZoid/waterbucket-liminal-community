package dev.waterbucket.liminal.client.equipment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.client.resources.PlayerSkin;

/** Tapered hand meshes and their joint hierarchy. Dimensions are in item-model pixels. */
public final class FieldGrip {
    private static final float[] RING_X = {-.67f, .67f, 1, 1, .67f, -.67f, -1, -1};
    private static final float[] RING_Y = {1, 1, .55f, -.55f, -1, -1, -.55f, .55f};

    private static final float PIXEL = 1f / 16;
    private static final float[] BASE_X = {-1.28f, -.42f, .44f, 1.23f};
    private static final float[] BASE_Z = {-2.03f, -2.17f, -2.02f, -1.78f};
    private static final float[] SPREAD = {-5, -1, 3, 9};
    private static final Bone[][] FINGERS = {
            finger(1.25f, .73f, .60f, .34f), finger(1.43f, .84f, .65f, .35f),
            finger(1.30f, .77f, .61f, .33f), finger(1.02f, .60f, .52f, .28f)
    };
    private static final Mesh PALM = mesh(false,
            ring(1.35f, -.07f, 1.02f, .52f),
            ring(.24f, 0, 1.47f, .65f),
            ring(-1.22f, .05f, 1.67f, .69f),
            ring(-2.09f, .04f, 1.63f, .5f));
    private static final Mesh WRIST = mesh(false,
            ring(2.58f, -.12f, 1.17f, .55f),
            ring(1.84f, -.10f, 1.03f, .51f),
            ring(1.12f, -.07f, 1.05f, .52f));
    private static final Mesh SLEEVE = mesh(true,
            ring(19f, -1.25f, 2.06f, 1.59f),
            ring(10.1f, -.50f, 1.80f, 1.32f),
            ring(6.4f, -.20f, 1.56f, 1.04f),
            ring(3.0f, -.08f, 1.31f, .66f),
            ring(2.24f, -.10f, 1.18f, .6f));
    private static final Bone THUMB_ROOT = bone(1.18f, .47f, .39f);
    private static final Bone THUMB_TIP = bone(.95f, .39f, .27f);

    public enum Pose {
        OPEN(12, 18, 11, -31, 23),
        LIGHT(-17, -51, -42, -18, -19),
        CAMERA(-9, -29, -27, -30, -20),
        CELL(27, 55, 31, -29, 4),
        DRESSING(18, 42, 30, -35, 8);

        final float root, middle, tip, thumbSpread, thumbCurl;
        Pose(float root, float middle, float tip, float thumbSpread, float thumbCurl) {
            this.root = root;
            this.middle = middle;
            this.tip = tip;
            this.thumbSpread = thumbSpread;
            this.thumbCurl = thumbCurl;
        }
    }

    private FieldGrip() {}

    /** The caller supplies the shared hand/equipment transform. */
    public static void render(PoseStack poses, MultiBufferSource buffers, LocalPlayer player,
                              int light, HumanoidArm arm, Pose pose, float operate) {
        var texture = ViewmodelLab.skin(player.getSkin());
        var out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture.texture()));
        boolean slim = texture.model() == PlayerSkin.Model.SLIM;
        boolean left = arm == HumanoidArm.LEFT;
        poses.pushPose();
        try {
            poses.scale((left ? -PIXEL : PIXEL) * (slim ? .82f : 1), PIXEL, PIXEL);
            // Palm pivot is at the wrist, forearm stays at a modest bend behind it.
            draw(PALM, poses, out, left, slim, false, light);
            draw(WRIST, poses, out, left, slim, false, light);
            poses.pushPose();
            poses.translate(0, -.13, 2.19);
            poses.mulPose(Axis.XP.rotationDegrees(pose == Pose.OPEN ? 21 : 15));
            poses.mulPose(Axis.YP.rotationDegrees(7));
            poses.translate(0, .13, -2.19);
            draw(SLEEVE, poses, out, left, slim, false, light);
            if (player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
                draw(SLEEVE, poses, out, left, slim, true, light);
            }
            poses.popPose();

            int curlDirection = pose == Pose.LIGHT || pose == Pose.CAMERA ? -1 : 1;
            for (int i = 0; i < FINGERS.length; i++) {
                poses.pushPose();
                poses.translate(BASE_X[i], -.03 - i * .035, BASE_Z[i]);
                poses.mulPose(Axis.YP.rotationDegrees(SPREAD[i] * (pose == Pose.OPEN ? 1 : .28f)));
                poses.mulPose(Axis.XP.rotationDegrees(pose.root + curlDirection * i * 2));
                var bones = FINGERS[i];
                draw(bones[0].shape, poses, out, left, slim, false, light);
                poses.translate(0, 0, -bones[0].length);
                poses.mulPose(Axis.XP.rotationDegrees(pose.middle + curlDirection * i * 2));
                draw(bones[1].shape, poses, out, left, slim, false, light);
                poses.translate(0, 0, -bones[1].length);
                poses.mulPose(Axis.XP.rotationDegrees(pose.tip));
                draw(bones[2].shape, poses, out, left, slim, false, light);
                poses.popPose();
            }

            poses.pushPose();
            poses.translate(-1.22, -.12, -.02);
            poses.mulPose(Axis.YP.rotationDegrees(-pose.thumbSpread));
            poses.mulPose(Axis.XP.rotationDegrees(pose.thumbCurl + curlDirection * operate * 25));
            draw(THUMB_ROOT.shape, poses, out, left, slim, false, light);
            poses.translate(0, 0, -THUMB_ROOT.length);
            poses.mulPose(Axis.YP.rotationDegrees(-18 - operate * 18));
            draw(THUMB_TIP.shape, poses, out, left, slim, false, light);
            poses.popPose();
        } finally {
            poses.popPose();
        }
    }

    private static Bone[] finger(float first, float second, float tip, float radius) {
        return new Bone[]{bone(first, radius, radius * .92f), bone(second, radius * .92f, radius * .84f),
                bone(tip, radius * .84f, radius * .59f)};
    }

    private static Bone bone(float length, float root, float tip) {
        return new Bone(length, mesh(false,
                ring(.12f, 0, root, root * .84f),
                ring(-length + .11f, 0, tip, tip * .82f),
                ring(-length - .08f, .02f, tip * .73f, tip * .64f)));
    }

    private record Bone(float length, Mesh shape) {}
    private record Ring(float z, float y, float width, float thickness) {}

    private static Ring ring(float z, float y, float width, float thickness) {
        return new Ring(z, y, width, thickness);
    }

    private static Mesh mesh(boolean cloth, Ring... rings) {
        float[] vertices = new float[((rings.length - 1) * 8 + 6) * 4 * 8];
        int offset = 0;
        for (int band = 1; band < rings.length; band++) {
            for (int i = 0; i < 8; i++) {
                float nx = RING_X[i] + RING_X[(i + 1) % 8];
                float ny = RING_Y[i] + RING_Y[(i + 1) % 8];
                float length = (float) Math.hypot(nx, ny);
                offset = vertex(vertices, offset, rings[band - 1], i, nx / length, ny / length, 0);
                offset = vertex(vertices, offset, rings[band - 1], i + 1, nx / length, ny / length, 0);
                offset = vertex(vertices, offset, rings[band], i + 1, nx / length, ny / length, 0);
                offset = vertex(vertices, offset, rings[band], i, nx / length, ny / length, 0);
            }
        }
        for (int end : new int[]{0, rings.length - 1}) {
            for (int i = 1; i < 7; i += 2) {
                float nz = end == 0 ? 1 : -1;
                offset = vertex(vertices, offset, rings[end], 0, 0, 0, nz);
                offset = vertex(vertices, offset, rings[end], i, 0, 0, nz);
                offset = vertex(vertices, offset, rings[end], i + 1, 0, 0, nz);
                offset = vertex(vertices, offset, rings[end], i + 2, 0, 0, nz);
            }
        }
        return new Mesh(vertices, cloth);
    }

    private static int vertex(float[] out, int at, Ring r, int side, float nx, float ny, float nz) {
        int i = side % 8;
        out[at++] = r.width * RING_X[i];
        out[at++] = r.y + r.thickness * RING_Y[i];
        out[at++] = r.z;
        out[at++] = side;
        out[at++] = r.z;
        out[at++] = nx;
        out[at++] = ny;
        out[at++] = nz;
        return at;
    }

    private record Mesh(float[] vertices, boolean cloth) {}

    private static void draw(Mesh mesh, PoseStack pose, VertexConsumer out, boolean left,
                             boolean slim, boolean overlay, int light) {
        int width = slim ? 3 : 4;
        int baseU = overlay ? (left ? 48 : 40) : (left ? 32 : 40);
        int baseV = overlay ? (left ? 48 : 32) : (left ? 48 : 16);
        float[] packed = mesh.vertices;
        var transform = pose.last();
        float inflate = overlay ? 1.10f : 1;
        for (int i = 0; i < packed.length; i += 8) {
            int quad = i - i % 32;
            int edge = (int) packed[quad + 3];
            float corner = packed[i + 3] - edge;
            float across = edge % 2 == 0 ? .15f + .70f * corner : .02f + .13f * corner;
            int face = ((edge + 1) / 2) % 4;
            if (left) {
                if (face % 2 == 1) face = 4 - face;
                across = 1 - across;
            }
            int faceStart = switch (face) {
                case 0 -> 4;
                case 1 -> 0;
                case 2 -> 8 + width;
                default -> 4 + width;
            };
            int faceWidth = face % 2 == 0 ? width : 4;
            float z = packed[i + 4];
            float u = baseU + faceStart + .4f + (faceWidth - .8f) * across;
            float v = baseV + 4.4f + (mesh.cloth
                    ? Math.clamp((19 - z) * .59f, 0, 9.8f)
                    : Math.clamp(10.2f - z * .22f, 9.6f, 11.2f));
            if (packed[i + 7] != 0) {
                u = baseU + 4 + (packed[i + 7] < 0 ? width : 0)
                        + (.5f + Math.clamp(packed[i] / 4.6f, -.39f, .39f)) * width;
                v = baseV + 2 + Math.clamp(packed[i + 1], -1.5f, 1.5f);
            }
            out.addVertex(transform, packed[i] * inflate, packed[i + 1] * inflate, z)
                    .setColor(-1).setUv(u / 64, v / 64)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(transform, packed[i + 5], packed[i + 6], packed[i + 7]);
        }
    }
}
