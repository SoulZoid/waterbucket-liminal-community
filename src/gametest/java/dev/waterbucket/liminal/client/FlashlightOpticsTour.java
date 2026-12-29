package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.server.Stalker;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class FlashlightOpticsTour {
    private FlashlightOpticsTour() {}

    static void play(ClientGameTestContext context) {
        context.getInput().resizeWindow(960, 540);
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && Atmosphere.status().depth() == 0
                    && FieldEquipment.floorView().contains(client.player.getX(), client.player.getZ()), 1_200);
            session.getClientWorld().waitForChunksRender(1_200);
            Vec3 origin = context.computeOnClient(client -> client.player.position());
            context.runOnClient(client -> {
                client.player.setXRot(89.99f);
                client.gui.getChat().clearMessages(false);
            });
            context.waitTicks(5);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().beam(), 100);
            for (int yaw = -180; yaw <= 180; yaw += 30) {
                int direction = yaw;
                context.runOnClient(client -> client.player.setYRot(direction));
                context.waitTicks(2);
                var floor = origin.add(0, .08, 0);
                if (context.computeOnClient(client -> FlashlightLight.sample(floor)) < .6) {
                    throw new AssertionError("Nadir illumination collapsed at yaw " + yaw);
                }
            }
            double lensDistance = context.computeOnClient(client ->
                    client.gameRenderer.getMainCamera().getPosition().distanceTo(FlashlightLight.eye()));
            System.out.println("FLASHLIGHT_LENS_DISTANCE " + lensDistance);
            if (!(lensDistance > .6 && lensDistance < 1.3))
                throw new AssertionError("Expected held lens ahead of eye, got " + lensDistance);
            context.takeScreenshot("flashlight-nadir");
            measure(context, "Flashlight lit nadir");

            var furniture = BlockPos.containing(origin).south(2);
            session.getServer().runOnServer(server -> {
                var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                level.setBlockAndUpdate(furniture, LiminalBlocks.state(Surface.OFFICE_CHAIR));
            });
            aim(context, Vec3.atCenterOf(furniture));
            context.takeScreenshot("flashlight-close-furniture");

            var lane = BlockPos.containing(origin).north(6);
            int stalker = session.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var level = player.serverLevel();
                for (int z = 1; z <= 12; z++) {
                    var floor = BlockPos.containing(origin).north(z).below();
                    level.setBlockAndUpdate(floor, LiminalBlocks.state(Surface.CERAMIC_FLOOR));
                    for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(floor.above(y), Blocks.AIR.defaultBlockState());
                }
                var monster = Stalker.TYPE.create(level, EntitySpawnReason.EVENT);
                if (monster == null) throw new AssertionError("Unable to create optical test subject");
                monster.setNoAi(true);
                monster.snapTo(Vec3.atBottomCenterOf(lane));
                monster.setYRot(0);
                monster.setYHeadRot(0);
                if (!level.addFreshEntity(monster)) throw new AssertionError("Unable to add optical test subject");
                return monster.getId();
            });
            context.waitFor(client -> client.level.getEntity(stalker) instanceof Stalker, 100);
            Vec3 subject = Vec3.atBottomCenterOf(lane).add(0, 2.28, .29);
            aim(context, subject);
            if (context.computeOnClient(client -> FlashlightLight.sample(subject)) < .1) {
                throw new AssertionError("Clear test subject received no directional light");
            }
            context.takeScreenshot("flashlight-eyeshine");
            context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
            context.waitTicks(10);
            double held = context.computeOnClient(client -> client.player.getEyePosition().distanceTo(FlashlightLight.eye()));
            System.out.println("FLASHLIGHT_THIRD_DISTANCE " + held);
            context.takeScreenshot("flashlight-front-grip");
            if (!(held > .2 && held < 1.7)) throw new AssertionError("Third person lens drifted from hand");
            context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
            context.waitTicks(10);
            context.takeScreenshot("flashlight-back-grip");
            context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            context.waitTicks(14);
            double clear = context.computeOnClient(client -> FlashlightLight.sample(subject));
            var barrier = lane.south(3);
            column(session.getServer(), barrier, Blocks.GLASS.defaultBlockState());
            context.waitFor(client -> {
                double level = FlashlightLight.sample(subject);
                return level > 0 && level < clear * .8;
            }, 100);
            session.getClientWorld().waitForChunksRender(400);
            context.waitTicks(5);
            context.takeScreenshot("flashlight-through-glass");
            context.waitTicks(14);
            column(session.getServer(), barrier, Blocks.IRON_BLOCK.defaultBlockState());
            context.waitFor(client -> FlashlightLight.sample(subject) == 0, 100);
            // The sampled state changes before the client has uploaded the replacement mesh.
            session.getClientWorld().waitForChunksRender(400);
            context.waitTicks(5);
            context.takeScreenshot("flashlight-occluded");
            context.waitTicks(14);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> !Atmosphere.status().beam(), 100);
            context.takeScreenshot("flashlight-off");
            measure(context, "Flashlight off");
            System.out.println("Verified nadir yaw sweep and clear, glass-filtered, opaque-blocked and off states in a generated floor.");
            var distant = BlockPos.containing(origin).south(25);
            session.getServer().runOnServer(server -> {
                var level = server.getPlayerList().getPlayers().getFirst().serverLevel();
                level.setBlockAndUpdate(furniture, Blocks.AIR.defaultBlockState());
                for (int z = 1; z <= 25; z++) {
                    var foot = BlockPos.containing(origin).south(z);
                    for (int y = 0; y <= 2; y++) level.setBlockAndUpdate(foot.above(y), Blocks.AIR.defaultBlockState());
                }
                var monster = (Stalker) level.getEntity(stalker);
                monster.snapTo(Vec3.atBottomCenterOf(distant), 180, 0);
                monster.setYBodyRot(180);
                monster.setYHeadRot(180);
            });
            Vec3 distantEyes = Vec3.atBottomCenterOf(distant).add(0, 2.28, -.29);
            aim(context, distantEyes);
            context.waitFor(client -> client.level.getEntity(stalker) instanceof Stalker target
                    && Math.abs(target.getZ() - distant.getZ() - .5) < .25, 100);
            context.takeScreenshot("flashlight-distant-dark");
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().beam() && FlashlightLight.sample(distantEyes) > .07, 100);
            double distantEnergy = context.computeOnClient(client -> FlashlightLight.sample(distantEyes));
            if (distantEnergy >= clear * .45) throw new AssertionError("Long-distance falloff is too weak");
            System.out.printf(java.util.Locale.ROOT, "Sampled beam at near and distant subjects %.3f / %.3f%n",
                    clear, distantEnergy);
            context.takeScreenshot("flashlight-distant-eyeshine");
            context.waitTicks(25);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> !Atmosphere.status().beam(), 100);
            context.runOnClient(client -> PhysicalClient.move(0, 1));
            context.waitFor(client -> PhysicalClient.slots(client.player.getId())[1] == 0, 140);
            context.waitTicks(15);
            context.getInput().pressKey(GLFW.GLFW_KEY_V);
            context.waitFor(client -> Atmosphere.status().beam() && FlashlightLight.active(), 100);
            context.waitTicks(12);
            var lateral = context.computeOnClient(client -> {
                var camera = client.gameRenderer.getMainCamera();
                return FlashlightLight.eye().subtract(camera.getPosition()).dot(new Vec3(camera.getLeftVector()));
            });
            context.takeScreenshot("left-hand-light");
            if (lateral < .15) throw new AssertionError("Left light did not follow slot transfer " + lateral);
            System.out.println("LEFT_LENS_OK " + lateral);
        }
    }

    private static void column(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server,
                               BlockPos foot, net.minecraft.world.level.block.state.BlockState block) {
        server.runOnServer(instance -> {
            var level = instance.getPlayerList().getPlayers().getFirst().serverLevel();
            for (int y = 0; y <= 2; y++) level.setBlockAndUpdate(foot.above(y), block);
        });
    }

    private static void aim(ClientGameTestContext context, Vec3 point) {
        context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, point));
        context.waitTicks(5);
    }

    private static void measure(ClientGameTestContext context, String scenario) {
        ExpeditionClientTest.measureFrameTime(context, scenario);
    }
}
