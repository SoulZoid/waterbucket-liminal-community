package dev.waterbucket.liminal.client.rendering;

import dev.waterbucket.liminal.client.equipment.ThermalVision;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.waterbucket.liminal.optics.FlashlightOptics;
import net.minecraft.util.Mth;
import dev.waterbucket.liminal.server.Stalker;

public final class StalkerRenderer extends MobRenderer<Stalker, StalkerRenderer.State, StalkerRenderer.Model> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "waterbucket_liminal", "textures/entity/stalker.png");

    private static final FlashlightOptics.Eyes EYES = new FlashlightOptics.Eyes(0xd5c397, .54f, 34, .48);

    public StalkerRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .22f);
        addLayer(new EyeshineLayer<>(this, EYES, new EyeshineLayer.Placement<State, Model>() {
            @Override public void toEyes(PoseStack pose, Model model) {
                model.torso.translateAndRotate(pose);
                model.head.translateAndRotate(pose);
            }

            @Override public float intensity(State state, int eye) {
                return eye == 0 ? state.leftEye : state.rightEye;
            }
        }));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(Stalker stalker, State state, float partialTick) {
        super.extractRenderState(stalker, state, partialTick);
        state.attack = stalker.getAttackAnim(partialTick);
        state.leftEye = state.rightEye = 0;
        if (!FlashlightLight.physicalBeam() || ThermalVision.active(state.distanceToCameraSq)) return;
        float yaw = state.bodyRot + state.yRot * .67f;
        Vec3 forward = Vec3.directionFromRotation(state.xRot * .65f, yaw);
        Vec3 side = Vec3.directionFromRotation(0, yaw + 90);
        Vec3 center = stalker.getPosition(partialTick).add(0, 2.28, 0).add(forward.scale(.29));
        state.leftEye = reflection(center.add(side.scale(-.061)), forward);
        state.rightEye = reflection(center.add(side.scale(.061)), forward);
    }

    private static float reflection(Vec3 eye, Vec3 forward) {
        Vec3 towardCamera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(eye);
        double distance = towardCamera.length();
        Vec3 direction = towardCamera.normalize();
        return (float) EYES.reflection(FlashlightLight.sample(eye), distance, forward, FlashlightLight.eye().subtract(eye).normalize(), direction);
    }

    static final class State extends LivingEntityRenderState {
        private float attack;
        private float leftEye, rightEye;
    }

    @Override
    public ResourceLocation getTextureLocation(State state) {
        return ThermalVision.active(state.distanceToCameraSq) ? ThermalVision.Signature.STALKER.texture() : TEXTURE;
    }

    static final class Model extends EntityModel<State> {
        private final ModelPart torso;
        private final ModelPart head;
        private final ModelPart leftArm;
        private final ModelPart rightArm;
        private final ModelPart leftLeg;
        private final ModelPart rightLeg;

        Model() {
            super(mesh().bakeRoot());
            torso = root().getChild("torso");
            head = torso.getChild("head");
            leftArm = torso.getChild("left_arm");
            rightArm = torso.getChild("right_arm");
            leftLeg = root().getChild("left_leg");
            rightLeg = root().getChild("right_leg");
        }

        private static LayerDefinition mesh() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            var torso = root.addOrReplaceChild("torso", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-4.5f, -11, -2.5f, 9, 12, 5)
                    .texOffs(28, 0).addBox(-3, 0, -2, 6, 5, 4), PartPose.offset(0, 1, 0));
            torso.addOrReplaceChild("left_plate", CubeListBuilder.create().texOffs(0, 51)
                    .addBox(-1, -2, -2, 4, 5, 4), PartPose.offsetAndRotation(3.75f, -9, 0, .1f, -.12f, .43f));
            torso.addOrReplaceChild("right_plate", CubeListBuilder.create().texOffs(20, 51)
                    .addBox(-3.2f, -3, -2, 4, 5, 4), PartPose.offsetAndRotation(-3.8f, -9, 0, -.16f, .15f, -.33f));
            torso.addOrReplaceChild("head", CubeListBuilder.create().texOffs(49, 0)
                    .addBox(-2.5f, -7, -4, 5, 7, 5)
                    .texOffs(69, 0).addBox(-1.6f, -4, -4.35f, 3.2f, 1, .5f),
                    PartPose.offset(0, -10, -.5f));
            torso.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(0, 21)
                    .addBox(-.5f, 0, -1.3f, 3, 12, 3)
                    .texOffs(14, 21).addBox(0, 11, -.7f, 2, 12, 2),
                    PartPose.offsetAndRotation(4.2f, -9, 0, 0, 0, -.13f));
            torso.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(26, 21)
                    .addBox(-2.5f, 0, -1.3f, 3, 12, 3)
                    .texOffs(40, 21).addBox(-2, 11, -.7f, 2, 12, 2),
                    PartPose.offsetAndRotation(-4.2f, -9, 0, 0, 0, .13f));
            root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(54, 21)
                    .addBox(-1.4f, 0, -1.2f, 3, 17, 3)
                    .texOffs(54, 43).addBox(-1.3f, 16, -2.7f, 3, 2, 4),
                    PartPose.offset(2.15f, 6, 0));
            root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(72, 21)
                    .addBox(-1.4f, 0, -1.2f, 3, 17, 3)
                    .texOffs(72, 43).addBox(-1.3f, 16, -2.7f, 3, 2, 4),
                    PartPose.offset(-2.15f, 6, 0));
            return LayerDefinition.create(mesh, 96, 64);
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            float stride = Mth.cos(state.walkAnimationPos * .59f) * Math.min(.72f, state.walkAnimationSpeed);
            torso.xRot = .14f + state.walkAnimationSpeed * .22f;
            torso.yRot = stride * .10f;
            torso.zRot = Mth.sin(state.ageInTicks * .057f) * .024f;
            head.xRot = state.xRot * Mth.DEG_TO_RAD * .65f - torso.xRot;
            head.yRot = state.yRot * Mth.DEG_TO_RAD * .67f;
            head.zRot = Mth.cos(state.ageInTicks * .037f) * .065f;
            leftLeg.xRot = stride;
            rightLeg.xRot = -stride;
            leftArm.xRot = -stride * .67f - .21f;
            float strike = Mth.sin(Mth.sqrt(state.attack) * Mth.PI);
            rightArm.xRot = stride * .67f - .21f - strike * 1.9f;
            rightArm.zRot += strike * .19f;
            torso.xRot += strike * .21f;
        }
    }
}
