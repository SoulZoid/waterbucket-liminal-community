package dev.waterbucket.liminal.client.equipment;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

/** Blockbench Java block-model elements in the flashlight's model space. */
public final class FlashlightGrip {
    private static final Model WIDE = load("wide");
    private static final Model SLIM = load("slim");
    private static final float PIXEL = 1f / 16;

    private FlashlightGrip() {}

    public static void render(PoseStack poses, MultiBufferSource buffers, LocalPlayer player,
                              int light, HumanoidArm arm) {
        var skin = ViewmodelLab.skin(player.getSkin());
        var model = skin.model() == PlayerSkin.Model.SLIM ? SLIM : WIDE;
        boolean left = arm == HumanoidArm.LEFT;
        var out = buffers.getBuffer(RenderType.entityCutoutNoCull(skin.texture()));
        poses.pushPose();
        try {
            poses.scale(left ? -PIXEL : PIXEL, PIXEL, PIXEL);
            for (Element box : model.elements) {
                boolean sleeve = box.name.equals("Sleeve");
                if (sleeve && !player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
                    continue;
                }
                poses.pushPose();
                if (box.rotation != null) {
                    var pivot = box.rotation.origin;
                    poses.translate(pivot[0] - 8, pivot[1] - 8, pivot[2] - 8);
                    poses.mulPose(Axis.XP.rotationDegrees(box.rotation.angle));
                    poses.translate(8 - pivot[0], 8 - pivot[1], 8 - pivot[2]);
                }
                var pose = poses.last();
                for (Direction face : Direction.values()) {
                    Face surface = box.faces.get(face.getName());
                    float[] uv = surface.uv;
                    float uOffset = left ? (sleeve ? 8 : -8) : 0;
                    float vOffset = left ? (sleeve ? 16 : 32) : 0;
                    for (int corner = 0; corner < 4; corner++) {
                        boolean right = corner >= 2;
                        boolean bottom = corner == 1 || corner == 2;
                        int bits = corner(face, right, bottom);
                        int uvCorner = (corner + surface.rotation / 90) % 4;
                        out.addVertex(pose, coordinate(box, bits, 0), coordinate(box, bits, 1), coordinate(box, bits, 2))
                                .setColor(-1)
                                .setUv((uv[uvCorner >= 2 ? 2 : 0] * 4 + uOffset) / 64,
                                        (uv[uvCorner == 1 || uvCorner == 2 ? 3 : 1] * 4 + vOffset) / 64)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                                .setNormal(pose, face.getStepX(), face.getStepY(), face.getStepZ());
                    }
                }
                poses.popPose();
            }
        } finally {
            poses.popPose();
        }
    }

    private static int corner(Direction face, boolean right, boolean bottom) {
        int x = right ? 1 : 0;
        int y = bottom ? 0 : 2;
        int z = bottom ? 0 : 4;
        return switch (face) {
            case UP -> x | 2 | z;
            case DOWN -> x | z;
            case WEST -> y | (right ? 0 : 4);
            case EAST -> 1 | y | (right ? 4 : 0);
            case NORTH -> (1 - x) | y;
            case SOUTH -> x | y | 4;
        };
    }

    private static float coordinate(Element element, int corner, int axis) {
        return ((corner & (1 << axis)) == 0 ? element.from[axis] : element.to[axis]) - 8;
    }

    private static Model load(String variant) {
        String path = "/assets/waterbucket_liminal/viewmodel/grip_" + variant + ".json";
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(FlashlightGrip.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, Model.class);
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException("Reading " + path, exception);
        }
    }

    private record Model(Element[] elements) {}
    private record Element(String name, float[] from, float[] to, Rotation rotation, Map<String, Face> faces) {}
    private record Rotation(float[] origin, float angle) {}
    private record Face(float[] uv, int rotation) {}
}
