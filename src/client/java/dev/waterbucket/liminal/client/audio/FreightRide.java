package dev.waterbucket.liminal.client.audio;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.network.LiftReady;
import dev.waterbucket.liminal.network.LiftRide;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

public final class FreightRide {
    private static final int READY_DELAY = Integer.getInteger("waterbucket_liminal.test_lift_ready_delay", 0);
    private static final float DOOR_TOP = 2.218f;
    private static final float SEAM_CENTER = 1;
    private static final float SEAM_HALF_WIDTH = .037f;
    private static final float LAMP_HALF_HEIGHT = .34f;
    private static final float CRUISE_SPEED = .15f;
    private static final FreightRide INSTANCE = new FreightRide();
    private BlockPos gate;
    private Motor motor;
    private int age;
    private int arrivalAge;
    private long departedAt;
    private long brakeAt;
    private boolean braking;
    private boolean descending;
    private boolean transferred;
    private boolean acknowledged;

    private FreightRide() {}

    public static boolean active() { return INSTANCE.gate != null; }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(LiftRide.TYPE, (ride, context) -> INSTANCE.accept(context.client(), ride));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> INSTANCE.clear(client));
        ClientTickEvents.END_CLIENT_TICK.register(INSTANCE::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(INSTANCE::drawShaft);
    }

    private void accept(Minecraft client, LiftRide ride) {
        gate = ride.gate();
        departedAt = ride.departedAt();
        brakeAt = ride.brakeAt();
        descending = ride.descending();
        switch (ride.phase()) {
            case DEPART -> {
                stopMotor(client);
                transferred = false;
                acknowledged = false;
                age = 0;
                braking = false;
                client.getSoundManager().play(new Motor("freight_start", false, .90f));
            }
            case TRANSFER -> {
                transferred = true;
                acknowledged = false;
                arrivalAge = 0;
            }
            case BRAKE -> { }

        }
    }

    private void tick(Minecraft client) {
        if (gate == null) return;
        if (client.level == null || client.player == null || !client.player.isAlive()
                || !client.level.dimension().equals(ComplexDimension.KEY)) {
            clear(client);
            return;
        }
        long now = client.level.getGameTime();
        if (brakeAt >= 0 && now >= brakeAt) {
            if (!braking) {
                braking = true;
                stopMotor(client);
                client.getSoundManager().play(new Motor("freight_stop", false, .90f));
            }
            if (now >= brakeAt + LiftRide.BRAKE_TICKS + LiftRide.SETTLE_TICKS) clear(client);
            return;
        }
        if (++age >= 18 && motor == null) {
            motor = new Motor("freight_motor", true, .60f);
            client.getSoundManager().play(motor);
        }
        if (!transferred || acknowledged || ++arrivalAge < READY_DELAY) return;
        var view = FieldEquipment.floorView();
        var status = Atmosphere.status();
        if (!status.liftArrival() || status.depth() != view.depth()
                || !view.contains(client.player.getX(), client.player.getZ())
                || !client.levelRenderer.isSectionCompiled(client.player.blockPosition())
                || !client.levelRenderer.isSectionCompiled(gate)
                || !client.levelRenderer.isSectionCompiled(gate.offset(2, 1, 1))
                || !client.level.hasChunkAt(gate.offset(0, 1, -2))
                || !client.level.hasChunkAt(gate.offset(1, 1, -2))
                || (view.geometry() >= OfficeArchitecture.REFINED_VERSION
                    && SharedFurniture.at(client.level, gate).isEmpty())
                || !ClientPlayNetworking.canSend(LiftReady.TYPE)) return;
        ClientPlayNetworking.send(new LiftReady(view.expedition(), view.depth(), departedAt));
        acknowledged = true;
    }

    private void drawShaft(WorldRenderContext context) {
        if (gate == null || context.consumers() == null || context.matrixStack() == null) return;
        Vec3 eye = context.camera().getPosition();
        if (eye.distanceToSqr(Vec3.atCenterOf(gate)) > 36 || eye.z < gate.getZ() + .6) return;
        var client = Minecraft.getInstance();
        if (client.player == null) return;
        boolean cabinCompiled = client.levelRenderer.isSectionCompiled(client.player.blockPosition())
                && client.levelRenderer.isSectionCompiled(gate)
                && client.levelRenderer.isSectionCompiled(gate.offset(2, 1, 1));
        boolean fallbackCabin = transferred && (!cabinCompiled
                || context.world().getBrightness(LightLayer.BLOCK, client.player.blockPosition()) < 7);
        if (fallbackCabin) drawCabin(context, eye);
        var out = context.consumers().getBuffer(RenderType.debugQuads());
        var pose = context.matrixStack().last().pose();
        double now = (double) context.world().getGameTime()
                + context.tickCounter().getGameTimeDeltaPartialTick(false);
        float x = (float) (gate.getX() - eye.x);
        float y = (float) (gate.getY() - eye.y);
        float z = (float) (gate.getZ() - eye.z);
        boolean fallbackDoors = transferred && (!cabinCompiled || SharedFurniture.at(context.world(), gate).isEmpty());
        if (fallbackDoors) {
            // Match the two returns and header around the leaves, including the panel-side corner.
            shaftQuad(out, pose, x - 1, y, x + .05f, y + DOOR_TOP, z + .85f, 0xff343739);
            shaftQuad(out, pose, x + 1.95f, y, x + 3, y + DOOR_TOP, z + .85f, 0xff343739);
            shaftQuad(out, pose, x - 1, y + DOOR_TOP, x + 3, y + 3, z + .85f, 0xff343739);
            shaftQuad(out, pose, x, y, x + SEAM_CENTER - SEAM_HALF_WIDTH, y + DOOR_TOP, z + .582f, 0xff424647);
            shaftQuad(out, pose, x + SEAM_CENTER + SEAM_HALF_WIDTH, y, x + 2, y + DOOR_TOP, z + .582f, 0xff424647);
        }
        shaftQuad(out, pose, x + .94f, y, x + 1.06f, y + DOOR_TOP, z + .498f, 0xff15191a);

        double elapsed = Math.max(0, now - departedAt);
        double travel = elapsed % LiftRide.LAMP_INTERVAL;
        if (brakeAt >= 0 && now >= brakeAt) {
            double brakingTicks = Math.min(now - brakeAt, LiftRide.BRAKE_TICKS);
            // Integrate a linear drop from cruise speed to zero.
            travel = brakingTicks * (1 - brakingTicks / (2 * LiftRide.BRAKE_TICKS));
        }
        float center = (float) (travel * CRUISE_SPEED) - LAMP_HALF_HEIGHT;
        if (center - LAMP_HALF_HEIGHT >= DOOR_TOP) return;
        if (!descending) center = DOOR_TOP - center;

        float seam = x + SEAM_CENTER;
        lampBand(out, pose, seam - SEAM_HALF_WIDTH, seam + SEAM_HALF_WIDTH, y, z + .499f, center,
                0xff15191a, 0xff839b92, true, true);
        lampBand(out, pose, seam - SEAM_HALF_WIDTH - .022f, seam - SEAM_HALF_WIDTH, y, z + .583f, center,
                0x0094b5a8, 0x5594b5a8, false, true);
        lampBand(out, pose, seam + SEAM_HALF_WIDTH, seam + SEAM_HALF_WIDTH + .022f, y, z + .583f, center,
                0x0094b5a8, 0x5594b5a8, true, false);
    }

    private static void lampBand(VertexConsumer out, Matrix4f pose, float left, float right,
                                 float y, float z, float center, int dark, int lit,
                                 boolean lightLeft, boolean lightRight) {
        for (int section = -1; section < 1; section++) {
            float bottom = Math.max(.028f, center + section * LAMP_HALF_HEIGHT);
            float top = Math.min(DOOR_TOP, center + (section + 1) * LAMP_HALF_HEIGHT);
            if (bottom >= top) continue;
            int low = lampColor(bottom, center, dark, lit);
            int high = lampColor(top, center, dark, lit);
            out.addVertex(pose, left, y + bottom, z).setColor(lightLeft ? low : dark);
            out.addVertex(pose, right, y + bottom, z).setColor(lightRight ? low : dark);
            out.addVertex(pose, right, y + top, z).setColor(lightRight ? high : dark);
            out.addVertex(pose, left, y + top, z).setColor(lightLeft ? high : dark);
        }
    }

    private static int lampColor(float height, float center, int dark, int lit) {
        float intensity = 1 - Math.abs(height - center) / LAMP_HALF_HEIGHT;
        return ARGB.lerp(Mth.clamp(intensity, 0, 1), dark, lit);
    }

    // Keep the enclosure visible between the position packet and the first compiled destination section.
    private void drawCabin(WorldRenderContext context, Vec3 eye) {
        var steel = LiminalBlocks.state(Surface.INDUSTRIAL_STEEL);
        var rubber = LiminalBlocks.state(Surface.RUBBER);
        var luminaire = LiminalBlocks.state(Surface.OFFICE_FIXTURE).setValue(BlockStateProperties.LIT, true);
        var stack = context.matrixStack();
        stack.pushPose();
        stack.translate(gate.getX() + 1 - eye.x, gate.getY() + 1.5 - eye.y, gate.getZ() + 2 - eye.z);
        stack.scale(.998f, .998f, .998f);
        stack.translate(-1, -1.5, -2);
        for (int x = -2; x <= 3; x++) {
            for (int z = 1; z <= 4; z++) {
                cabinBlock(context, rubber, x, -1, z);
                if (x == -2 || x == 3 || z == 4) {
                    for (int y = 0; y < 3; y++) cabinBlock(context, steel, x, y, z);
                } else {
                    cabinBlock(context, steel, x, 3, z);
                }
            }
        }
        cabinBlock(context, luminaire, 0, 2, 2);
        cabinBlock(context, LiminalBlocks.state(Surface.LIFT_PANEL), 2, 1, 1);
        stack.popPose();
    }

    private static void cabinBlock(WorldRenderContext context, BlockState state,
                                   int x, int y, int z) {
        var stack = context.matrixStack();
        stack.pushPose();
        stack.translate(x, y, z);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, stack, context.consumers(), LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY);
        stack.popPose();
    }

    private static void shaftQuad(VertexConsumer out, Matrix4f pose,
                                  float left, float bottom, float right, float top, float z, int color) {
        out.addVertex(pose, left, bottom, z).setColor(color);
        out.addVertex(pose, right, bottom, z).setColor(color);
        out.addVertex(pose, right, top, z).setColor(color);
        out.addVertex(pose, left, top, z).setColor(color);
    }

    private void stopMotor(Minecraft client) {
        if (motor != null) client.getSoundManager().stop(motor);
        motor = null;
    }

    private void clear(Minecraft client) {
        stopMotor(client);
        gate = null;
    }

    private static final class Motor extends AbstractSoundInstance {
        Motor(String name, boolean looping, float volume) {
            super(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", name),
                    SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.looping = looping;
            this.volume = volume;
            relative = true;
            attenuation = Attenuation.NONE;
        }
    }
}
