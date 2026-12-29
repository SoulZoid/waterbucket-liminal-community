package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.server.HorrorTestActions;
import dev.waterbucket.liminal.server.Stalker;
import dev.waterbucket.liminal.survival.Flashlight;
import dev.waterbucket.liminal.survival.CameraMode;
import net.minecraft.world.effect.MobEffects;
import java.util.Locale;
import java.nio.file.Files;
import java.nio.file.Path;
import com.google.gson.JsonParser;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.PhysicalScreen;
import dev.waterbucket.liminal.interaction.FieldTarget;
import dev.waterbucket.liminal.network.SupplyAction;
import org.lwjgl.glfw.GLFW;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

public final class ExpeditionClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if ("1".equals(System.getenv("LIMINAL_ASSET_LAB"))) {
            AssetLab.play(context);
            return;
        }
        if (System.getProperty("waterbucket_liminal.physical_tour") != null) {
            new PhysicalTour(context).play();
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.foundry_multiplayer")) {
            FoundryMultiplayerTour.run(context);
            return;
        }
        if (System.getProperty("waterbucket_liminal.foundry_tour") != null) {
            FoundryTour.capture(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.standard_meridian_capture")) {
            StandardMeridianCapture.play(context, System.getProperty("waterbucket_liminal.smoke_address"));
            return;
        }
        if ("1".equals(System.getenv("LIMINAL_INJURY_CHECK"))) {
            if (LiftVisualTour.ACCEPTANCE) throw new AssertionError("Separate survival diagnostic only");
            verifyOfficeInjury(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.refined_lift_tour")) {
            LiftVisualTour.play(context);
            return;
        }
        if (System.getProperty("waterbucket_liminal.commercial_office_seed") != null) {
            CommercialOfficeTour.play(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.meridian_tour")) {
            String address = System.getProperty("waterbucket_liminal.smoke_address");
            if (address == null) MeridianTour.play(context);
            else MeridianTour.observe(context, address);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.foundation_tour")) {
            FoundationTour.play(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.flashlight_optics_tour")) {
            FlashlightOpticsTour.play(context);
            FlashlightFurnitureTour.play(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.flashlight_furniture_tour")) {
            FlashlightFurnitureTour.play(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.acoustic_tour")) {
            AcousticTour.play(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.viewmodel_tour")) {
            ViewmodelTour.capture(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.office_tour")) {
            OfficeTour.play(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.equipment_tour")) {
            captureEquipment(context);
            return;
        }
        boolean benchmark = Boolean.getBoolean("waterbucket_liminal.benchmark_tour");
        if (Boolean.getBoolean("waterbucket_liminal.procedural_tour")) {
            ProceduralTour.capture(context);
            if (!benchmark) return;
        }
        if (benchmark) {
            BenchmarkTour.capture(context);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.visual_tour")) {
            VisualTour.capture(context);
            return;
        }
        String smokeAddress = System.getProperty("waterbucket_liminal.smoke_address");
        if (smokeAddress != null) {
            String groupRole = System.getProperty("waterbucket_liminal.group_role");
            if (groupRole == null) connectToDedicated(context, smokeAddress);
            else joinGroup(context, smokeAddress, groupRole);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.horror_tour")) {
            captureHorror(context);
            return;
        }
        TestWorldSave save;
        long seed = 719;
        var floor = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT).generate(seed, 0, null, null);
        var room = floor.rooms().stream().filter(candidate -> candidate.id() != floor.entry()
                && candidate.id() != floor.exit()).findFirst().orElseThrow();
        Pocket pocket = new Pocket(0, 0);
        double checkpointX = pocket.x() + room.x() + .5;
        double checkpointZ = pocket.z() + room.z() + .5;
        String visit = teleportCommand(checkpointX, checkpointZ);
        var exit = floor.rooms().get(floor.exit());
        String depart = teleportCommand(pocket.x() + exit.x() + .5, pocket.z() + exit.z() + .5);

        try (var session = context.worldBuilder().create()) {
            awaitAdventure(context);
            session.getServer().runCommand("execute as @a run liminal end");
            context.waitFor(client -> client.player != null && Math.abs(client.player.getX()) < 3, 400);
            context.waitTicks(160); // Allow the retired slot to finish clearing.
            session.getServer().runCommand("execute as @a run liminal dev start " + seed);
            awaitAdventure(context);
            context.waitFor(client -> client.player != null && client.level != null
                    && client.level.getBlockState(client.player.blockPosition().below()).equals(LiminalBlocks.state(Surface.ARRIVAL)), 600);
            session.getClientWorld().waitForChunksRender(1_200);
            context.runOnClient(client -> client.gui.getChat().clearMessages(false));
            context.waitTicks(12);
            context.takeScreenshot("waterbucket-liminal-arrival");

            session.getServer().runCommand(visit);
            awaitCheckpoint(context, checkpointX, checkpointZ);
            context.waitTicks(10);
            save = session.getWorldSave();
        }

        try (var session = save.open()) {
            awaitAdventure(context);
            awaitCheckpoint(context, checkpointX, checkpointZ);
            session.getServer().runCommand(depart);
            context.waitFor(client -> client.player != null && client.player.getZ() > pocket.opposite().z(), 1_200);
            session.getServer().runCommand("kill @a");
            context.waitFor(client -> client.screen instanceof DeathScreen, 400);
            context.waitTicks(24);
            context.takeScreenshot("liminal-death");
            context.clickScreenButton("Observe");
            context.waitFor(client -> client.player != null && client.level != null
                    && client.level.dimension().equals(ComplexDimension.KEY)
                    && client.gameMode.getPlayerMode() == GameType.SPECTATOR, 600);
        }
    }

    static void cycleSensor(ClientGameTestContext context) {
        context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
        try {
            context.waitFor(client -> client.player.isCrouching(), 40);
            context.waitTicks(2);
            context.getInput().pressKey(GLFW.GLFW_KEY_R);
            context.waitTicks(2);
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
        }
        context.waitFor(client -> !client.player.isCrouching(), 40);
    }

    private static void captureEquipment(ClientGameTestContext context) {
        TestWorldSave save;
        int cameraCharge;
        try (var session = context.worldBuilder().create()) {
            awaitAdventure(context);
            session.getClientWorld().waitForChunksRender(1_200);
            context.waitTicks(10);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().beam(), 200);
            context.takeScreenshot("field-flashlight");
            session.getServer().runOnServer(server ->
                    new Flashlight(35, 1, 0, "", -1).save(server.getPlayerList().getPlayers().getFirst()));
            context.waitFor(client -> Atmosphere.status().charge() < 10, 100);
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            try {
                context.waitFor(client -> client.player != null && client.player.isCrouching(), 100);
                context.getInput().pressKey(GLFW.GLFW_KEY_R);
                context.waitFor(client -> Atmosphere.status().spares() == 0 && Atmosphere.status().charge() > 95, 100);
                context.waitTicks(4);
                context.takeScreenshot("field-reload");
            } finally {
                context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            }
            context.getInput().pressKey(GLFW.GLFW_KEY_2);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 1 && !Atmosphere.status().beam(), 200);
            context.getInput().pressKey(GLFW.GLFW_KEY_R);
            context.waitTicks(10);
            if (context.computeOnClient(client -> Atmosphere.status().beam())) {
                throw new AssertionError("Camera selection permitted a flashlight action");
            }
            context.takeScreenshot("field-camera");
            measureFrameTime(context, "Field camera standard");
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitTicks(8);
            cycleSensor(context);
            context.waitFor(client -> Atmosphere.status().cameraMode() == CameraMode.LOW_LIGHT, 200);
            context.takeScreenshot("field-low-light");
            cycleSensor(context);
            context.waitFor(client -> Atmosphere.status().cameraMode() == CameraMode.INFRARED
                    && Atmosphere.status().cameraCharge() < 100, 300);
            context.takeScreenshot("field-infrared");
            measureFrameTime(context, "Field camera infrared");
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            Path snapshots = context.computeOnClient(client -> client.gameDirectory.toPath().resolve("snapshots"));
            Path photo = awaitPhoto(context, snapshots, "infrared");
            if (!photo.getParent().getParent().getFileName().toString().startsWith("expedition-")) {
                throw new AssertionError("Photo was not stored under its expedition");
            }
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            try {
                context.waitFor(client -> client.player != null && client.player.isCrouching(), 100);
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
                awaitPhoto(context, snapshots, "diagnostic");
            } finally {
                context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            }
            cycleSensor(context);
            context.waitFor(client -> Atmosphere.status().cameraMode() == CameraMode.THERMAL, 200);
            int target = session.getServer().computeOnServer(server ->
                    HorrorTestActions.placeStalker(server.getPlayerList().getPlayers().getFirst()).getId());
            context.waitFor(client -> client.level != null && client.level.getEntity(target) instanceof Stalker, 200);
            context.waitTicks(15);
            Path thermal = context.takeScreenshot("field-thermal-stalker");
            session.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var stalker = (Stalker) player.serverLevel().getEntity(target);
                HorrorTestActions.occludeStalker(player, stalker);
            });
            context.waitTicks(25);
            Path obscured = context.takeScreenshot("field-thermal-occluded");
            if (thermalPixels(thermal) < 30 || thermalPixels(obscured) >= thermalPixels(thermal) / 3) {
                throw new AssertionError("The thermal signature did not disappear behind the opaque test wall");
            }
            if (Boolean.getBoolean("waterbucket_liminal.f2_tour")) ProceduralTour.nativeScreenshot(context, 2);
            context.getInput().pressKey(GLFW.GLFW_KEY_E);
            context.waitFor(client -> client.screen instanceof PhysicalScreen, 200);
            context.waitFor(client -> ((PhysicalScreen) client.screen).slotCenter(0) != null, 200);
            context.takeScreenshot("field-equipment-screen");
            context.runOnClient(client -> {
                var carry = (PhysicalScreen) client.screen;
                int[] slots = dev.waterbucket.liminal.client.equipment.PhysicalClient.slots(client.player.getId());
                for (int slot = 0; slot < dev.waterbucket.liminal.survival.PhysicalKit.CARGO; slot++) {
                    if (slots[slot] != dev.waterbucket.liminal.survival.PhysicalKit.CAMERA) continue;
                    var point = carry.slotCenter(slot);
                    carry.mouseClicked(point.x, point.y, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                    return;
                }
                throw new AssertionError("Missing camcorder for the contextual photograph gallery");
            });
            context.waitFor(client -> client.screen != null
                    && client.screen.getTitle().getString().equals("Photographs"), 200);
            context.waitTicks(25);
            context.takeScreenshot("field-gallery");
            cameraCharge = context.computeOnClient(client -> Atmosphere.status().cameraCharge());
            save = session.getWorldSave();
        }
        try (var session = save.open()) {
            awaitAdventure(context);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 1
                    && Atmosphere.status().cameraMode() == CameraMode.STANDARD
                    && Math.abs(Atmosphere.status().cameraCharge() - cameraCharge) <= 1, 250);
            verifyWorldInteractions(context, session.getServer());
        }
    }

    private static void verifyWorldInteractions(ClientGameTestContext context, TestServerContext server) {
        context.getInput().pressKey(GLFW.GLFW_KEY_1);
        context.waitFor(client -> Atmosphere.status().selectedSlot() == 0, 100);
        var pos = server.computeOnServer(instance -> {
            var player = instance.getPlayerList().getPlayers().getFirst();
            var doorPosition = player.blockPosition().relative(player.getDirection(), 2);
            var door = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
                    player.getDirection());
            player.serverLevel().setBlock(doorPosition, door, 2);
            player.serverLevel().setBlock(doorPosition.above(),
                    door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 2);
            return doorPosition;
        });
        context.runOnClient(client -> client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos.above())));
        context.waitFor(client -> FieldEquipment.target(client) != null
                && FieldEquipment.target(client).kind() == FieldTarget.Kind.DOOR, 100);
        context.waitTicks(5);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> client.level.getBlockState(pos).getValue(BlockStateProperties.OPEN), 100);
        context.runOnClient(client -> {
            var upper = pos.above();
            var shape = client.level.getBlockState(upper).getShape(client.level, upper).bounds();
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                    Vec3.atLowerCornerOf(upper).add(shape.getCenter()));
        });
        context.waitFor(client -> FieldEquipment.target(client) != null
                && FieldEquipment.target(client).kind() == FieldTarget.Kind.DOOR, 100);
        context.waitTicks(5);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> !client.level.getBlockState(pos).getValue(BlockStateProperties.OPEN), 100);
        if (context.computeOnClient(client -> Atmosphere.status().beam())) {
            throw new AssertionError("Door interaction also toggled the flashlight");
        }

        context.runOnClient(client -> client.player.setXRot(-90));
        context.waitTicks(6);
        requestPrimary(context, new FieldTarget.Key(FieldTarget.Kind.DOOR, pos.above().asLong()));
        context.waitTicks(5);
        if (context.computeOnClient(client -> client.level.getBlockState(pos).getValue(BlockStateProperties.OPEN)
                || Atmosphere.status().beam())) {
            throw new AssertionError("A stale target request operated the door or activated held equipment");
        }

        for (int depth = 1; depth <= 4; depth++) {
            server.runCommand("execute as @a run liminal dev depth " + depth);
            int next = depth;
            context.waitFor(client -> Atmosphere.status().depth() == next && !Atmosphere.status().liftArrival()
                    && FieldEquipment.floorView().depth() == next, 1_200);
            var cache = context.computeOnClient(client -> FieldEquipment.floorView().cache());
            if (cache == null) continue;
            requestPrimary(context, new FieldTarget.Key(FieldTarget.Kind.CACHE, cache.asLong()));
            context.waitTicks(8);
            if (context.computeOnClient(client -> Atmosphere.status().cacheClaimed())) {
                throw new AssertionError("An out-of-range cache was collected");
            }
            server.runOnServer(instance -> {
                var player = instance.getPlayerList().getPlayers().getFirst();
                var level = player.serverLevel();
                level.setBlockAndUpdate(cache.above(), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(cache.above(2), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(cache.above(3), Blocks.AIR.defaultBlockState());
            });
            server.runCommand("execute in waterbucket_liminal:complex run tp @a " + (cache.getX() + .5)
                    + " " + (cache.getY() + 1) + " " + (cache.getZ() + .5) + " 0 90");
            context.waitFor(client -> FieldEquipment.target(client) != null
                    && FieldEquipment.target(client).kind() == FieldTarget.Kind.CACHE, 300);
            context.waitTicks(8);
            if (context.computeOnClient(client -> Atmosphere.status().cacheClaimed())) {
                throw new AssertionError("Cache collected without an interaction");
            }
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().cacheClaimed(), 100);
            int stock = context.computeOnClient(client -> Atmosphere.status().spares() + Atmosphere.status().aid());
            context.waitTicks(8);
            requestPrimary(context, new FieldTarget.Key(FieldTarget.Kind.CACHE, cache.asLong()));
            context.waitTicks(8);
            if (context.computeOnClient(client -> Atmosphere.status().spares() + Atmosphere.status().aid() != stock
                    || Atmosphere.status().beam())) {
                throw new AssertionError("Replaying a cache claim changed equipment");
            }
            System.out.println("Door priority, stale targeting, cache range and duplicate-claim handling verified.");
            return;
        }
        throw new AssertionError("No cache generated on the first four eligible floors");
    }

    static void requestPrimary(ClientGameTestContext context, FieldTarget.Key target) {
        context.runOnClient(client -> {
            ClientPlayNetworking.send(new SupplyAction(SupplyAction.Mode.PRIMARY_PRESS, target));
            ClientPlayNetworking.send(new SupplyAction(SupplyAction.Mode.PRIMARY_RELEASE));
        });
    }

    static void measureFrameTime(ClientGameTestContext context, String scene) {
        long[] samples = new long[24];
        for (int i = 0; i < samples.length; i++) {
            context.waitTick();
            samples[i] = context.computeOnClient(client -> client.getFrameTimeNs());
        }
        java.util.Arrays.sort(samples);
        System.out.printf(Locale.ROOT, "%s frame sample median %.2f ms p95 %.2f ms%n",
                scene, samples[12] / 1_000_000.0, samples[22] / 1_000_000.0);
    }

    private static Path awaitPhoto(ClientGameTestContext context, Path snapshots, String mode) {
        for (int tick = 0; tick < 500; tick++) {
            if (Files.isDirectory(snapshots)) {
                try (var files = Files.walk(snapshots)) {
                    var metadata = files.filter(path -> path.toString().endsWith(".json")).toList();
                    for (Path path : metadata) {
                        String filename = path.getFileName().toString();
                        Path photo = path.resolveSibling(filename.substring(0, filename.length() - 5) + ".png");
                        var object = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                        if (Files.size(photo) > 0 && object.get("depth").getAsInt() == 0 && object.has("seed")
                                && object.get("mode").getAsString().equals(mode)) return photo;
                    }
                } catch (java.io.IOException | com.google.gson.JsonParseException incomplete) {
                    // A write can still be in progress.
                }
            }
            context.waitTick();
        }
        throw new AssertionError("Camera did not save a PNG and its diagnostic metadata");
    }

    private static int thermalPixels(Path image) {
        try {
            var pixels = javax.imageio.ImageIO.read(image.toFile());
            int count = 0;
            for (int y = pixels.getHeight() / 5; y < pixels.getHeight() * 3 / 4; y++) {
                for (int x = pixels.getWidth() / 3; x < pixels.getWidth() * 2 / 3; x++) {
                    int rgb = pixels.getRGB(x, y);
                    int red = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
                    if (blue > 90 && red > green * 1.22 && blue > red * 1.1) count++;
                }
            }
            return count;
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    /** Independent diagnostic. Stage two close encounters with normal watch ticks and a full respite. */
    private static void verifyOfficeInjury(ClientGameTestContext context) {
        context.getInput().resizeWindow(854, 480);
        try (var session = context.worldBuilder().create()) {
            context.waitFor(c -> c.player != null && FieldEquipment.floorView().geometry() >= 12
                    && c.gameMode.getPlayerMode() == GameType.ADVENTURE && Atmosphere.status().depth() == 0, 1200);
            var server = session.getServer();
            int[] id = {server.computeOnServer(mc ->
                    HorrorTestActions.placeStalker(mc.getPlayerList().getPlayers().getFirst(), 3).getId())};
            int firstStrike = -1;
            boolean injured = false;
            for (int second = 0; second < 65; second++) {
                context.waitTicks(20);
                if (context.computeOnClient(c -> c.screen instanceof DeathScreen)) break;
                if (injured && second == firstStrike + 16) {
                    id[0] = server.computeOnServer(mc -> {
                        var player = mc.getPlayerList().getPlayers().getFirst();
                        player.serverLevel().getEntity(id[0]).discard();
                        return HorrorTestActions.placeStalker(player, 3).getId();
                    });
                }
                server.runOnServer(mc -> {
                    var player = mc.getPlayerList().getPlayers().getFirst();
                    if (player.isAlive()) {
                        var resident = (Stalker) player.serverLevel().getEntity(id[0]);
                        HorrorTestActions.attack(player, resident);
                        System.out.println("CONTACT distance=" + player.distanceTo(resident) + " health=" + player.getHealth());
                    }
                });
                if (!injured && context.computeOnClient(c -> c.player != null && c.player.isAlive()
                        && c.player.hasEffect(MobEffects.SLOWNESS))) {
                    injured = true;
                    firstStrike = second;
                    context.takeScreenshot("office-first-injury");
                    System.out.println("OFFICE_INJURY second=" + second);
                }
            }
            if (!injured) throw new AssertionError("No nonlethal first strike");
            context.waitFor(c -> c.screen instanceof DeathScreen, 100);
            context.waitTicks(24);
            context.takeScreenshot("office-second-strike");
            context.clickScreenButton("Observe");
            context.waitFor(c -> c.player != null && c.level != null && c.level.dimension().equals(ComplexDimension.KEY)
                    && c.gameMode.getPlayerMode() == GameType.SPECTATOR, 600);
            System.out.println("OFFICE_SECOND_STRIKE_AND_OBSERVE_OK");
        }
    }

    private static void captureHorror(ClientGameTestContext context) {
        TestWorldSave save;
        try (var session = context.worldBuilder().create()) {
            awaitAdventure(context);
            session.getClientWorld().waitForChunksRender(1_200);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> Atmosphere.status().beam(), 200);
            context.waitFor(client -> Atmosphere.status().charge() < 100, 300);
            session.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                new Flashlight(30, 1, 1, "", -1).save(player);
            });
            context.waitFor(client -> Atmosphere.status().charge() <= 7, 200);
            context.getInput().pressKey(GLFW.GLFW_KEY_R);
            context.waitFor(client -> Atmosphere.status().charge() > 95 && Atmosphere.status().spares() == 0, 200);
            session.getServer().runOnServer(server ->
                    HorrorTestActions.dimLighting(server.getPlayerList().getPlayers().getFirst()));
            context.waitFor(client -> Atmosphere.status().ballastFault(), 200);
            context.takeScreenshot("liminal-ballast-fault");
            context.waitFor(client -> !Atmosphere.status().ballastFault(), 200);
            int id = session.getServer().computeOnServer(server ->
                    HorrorTestActions.placeStalker(server.getPlayerList().getPlayers().getFirst()).getId());
            context.waitFor(client -> client.level != null && client.level.getEntity(id) instanceof Stalker, 200);
            context.waitTicks(12);
            context.takeScreenshot("liminal-stalker-flashlight");
            if (Boolean.getBoolean("waterbucket_liminal.f2_tour")) ProceduralTour.nativeScreenshot(context, 2);
            session.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var stalker = (Stalker) player.serverLevel().getEntity(id);
                HorrorTestActions.startPursuit(player, stalker);
            });
            context.waitFor(client -> client.player != null && client.level != null
                    && client.level.getEntity(id) instanceof Stalker stalker
                    && stalker.distanceToSqr(client.player) < 4.5, 160);
            session.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                HorrorTestActions.attack(player, (Stalker) player.serverLevel().getEntity(id));
            });
            context.waitFor(client -> client.player != null && client.player.hasEffect(MobEffects.SLOWNESS), 200);
            context.takeScreenshot("liminal-stalker-injury");
            save = session.getWorldSave();
        }
        try (var session = save.open()) {
            awaitAdventure(context);
            context.waitFor(client -> client.player != null && client.player.hasEffect(MobEffects.SLOWNESS)
                    && Atmosphere.status().spares() == 0 && Atmosphere.status().aid() == 1
                    && !Atmosphere.status().beam(), 400);
            context.getInput().pressKey(GLFW.GLFW_KEY_3);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 2, 200);
            context.getInput().holdMouseFor(GLFW.GLFW_MOUSE_BUTTON_RIGHT, 5);
            context.waitTicks(35);
            assertTreatmentInterrupted(context);
            context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            try {
                context.waitTicks(8);
                context.getInput().scroll(1);
                context.waitFor(client -> Atmosphere.status().selectedSlot() == 1, 200);
                context.waitTicks(30);
                assertTreatmentInterrupted(context);
            } finally {
                context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            }
            context.getInput().pressKey(GLFW.GLFW_KEY_3);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 2, 200);
            context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitTicks(6);
            save = session.getWorldSave();
        }
        context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);

        try (var session = save.open()) {
            awaitAdventure(context);
            context.waitFor(client -> Atmosphere.status().selectedSlot() == 2, 200);
            context.waitTicks(35);
            assertTreatmentInterrupted(context);
            context.getInput().holdMouseFor(GLFW.GLFW_MOUSE_BUTTON_RIGHT, 40);
            context.waitFor(client -> !client.player.hasEffect(MobEffects.SLOWNESS)
                    && Atmosphere.status().aid() == 0, 200);

            session.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                Flashlight light = Flashlight.read(player);
                new Flashlight(light.charge(), light.spares(), 1, light.cacheExpedition(), light.cacheDepth()).save(player);
                player.setHealth(9);
            });
            context.waitFor(client -> Atmosphere.status().aid() == 1 && client.player.getHealth() <= 9, 200);
            context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            try {
                context.waitTicks(6);
                session.getServer().runCommand("kill @a");
                context.waitFor(client -> client.screen instanceof DeathScreen, 120);
                if (session.getServer().computeOnServer(server ->
                        Flashlight.read(server.getPlayerList().getPlayers().getFirst()).aid()) != 1) {
                    throw new AssertionError("Death during treatment consumed the dressing");
                }
            } finally {
                context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            }
            System.out.println("Treatment completion and cancellation by release, switching, disconnect, and death verified.");
        }
    }

    private static void assertTreatmentInterrupted(ClientGameTestContext context) {
        if (!context.computeOnClient(client -> client.player.hasEffect(MobEffects.SLOWNESS)
                && Atmosphere.status().aid() == 1)) {
            throw new AssertionError("Interrupted treatment healed the player or spent the dressing");
        }
    }

    private static void joinGroup(ClientGameTestContext context, String address, String role) {
        boolean leader = role.equals("Leader");
        String peer = leader ? "LiminalGuest" : "LiminalLeader";
        connect(context, address);
        try {
            awaitAdventure(context);
            context.waitFor(client -> client.getConnection() != null
                    && client.getConnection().getOnlinePlayers().stream()
                            .anyMatch(info -> info.getProfile().getName().equals(peer)), 2_400);
            if (leader) {
                context.runOnClient(client -> client.player.connection.sendCommand("liminal invite " + peer));
            } else {
                for (int attempt = 0; attempt < 20 && !context.computeOnClient(client -> seesPeer(client, peer)); attempt++) {
                    context.runOnClient(client -> client.player.connection.sendCommand("liminal join " + peer));
                    context.waitTicks(40);
                }
            }
            context.waitFor(client -> seesPeer(client, peer), 900);
            if (Boolean.getBoolean("waterbucket_liminal.director_lift_smoke")) {
                DirectorLiftTour.run(context, address, leader, peer);
                return;
            }
            if (Boolean.getBoolean("waterbucket_liminal.refined_lift_group")) {
                LiftVisualTour.group(context, role, peer);
                return;
            }
            if (Boolean.getBoolean("waterbucket_liminal.office_sync_probe")) {
                StandardMeridianCapture.verifyReceptionSync(context, role);
            }
            context.waitFor(client -> client.level != null && client.level.players().stream()
                    .anyMatch(player -> player.getGameProfile().getName().equals(peer)
                            && dev.waterbucket.liminal.client.equipment.FieldEquipment.visibleSlot(player) == 0), 300);
            context.runOnClient(client -> {
                var teammate = client.level.players().stream()
                        .filter(player -> player.getGameProfile().getName().equals(peer)).findFirst().orElseThrow();
                if (client.player.distanceToSqr(teammate) < 2.25) {
                    throw new AssertionError("Expedition players spawned inside one another");
                }
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, teammate.getEyePosition());
                client.gui.getChat().clearMessages(false);
                client.getToastManager().clear();
            });
            context.waitTicks(40);
            context.takeScreenshot("liminal-multiplayer-" + role.toLowerCase(Locale.ROOT));
            if (Boolean.getBoolean("waterbucket_liminal.f2_tour")) ProceduralTour.nativeScreenshot(context, 2);
            if (leader) {
                context.waitTicks(50);
                context.getInput().pressKey(GLFW.GLFW_KEY_2);
                context.waitFor(client -> Atmosphere.status().selectedSlot() == 1, 200);
                context.waitTicks(150);
            } else {
                context.waitFor(client -> client.level != null && client.level.players().stream().anyMatch(player ->
                        player.getGameProfile().getName().equals(peer)
                        && dev.waterbucket.liminal.client.equipment.FieldEquipment.visibleSlot(player) == 1), 400);
                context.takeScreenshot("field-multiplayer-camera");
            }
            if (Boolean.getBoolean("waterbucket_liminal.office_group")) {
                boolean disconnectDuringLift = Boolean.getBoolean("waterbucket_liminal.disconnect_during_lift");
                OfficeTour.playGroup(context, leader, peer, disconnectDuringLift && !leader ? address : null);
                if (disconnectDuringLift) {
                    context.waitTicks(30);
                    return;
                }
                if (leader) {
                    context.waitFor(client -> !seesPeer(client, peer), 400);
                    context.waitFor(client -> seesPeer(client, peer), 600);
                } else {
                    context.runOnClient(client -> client.disconnect(new TitleScreen()));
                    context.waitFor(client -> client.level == null && client.getConnection() == null);
                    context.waitTicks(20);
                    connect(context, address);
                    context.waitFor(client -> seesPeer(client, peer) && Atmosphere.status().depth() == 1
                            && Atmosphere.status().selectedSlot() == 0, 600);
                }
                System.out.println("Party and field selection survived a post-lift reconnect.");
                context.waitTicks(30);
            }
        } finally {
            context.runOnClient(client -> {
                if (client.getConnection() != null) client.disconnect(new TitleScreen());
            });
        }
    }

    private static boolean seesPeer(net.minecraft.client.Minecraft client, String name) {
        if (client.level == null || client.player == null) return false;
        var floor = FieldEquipment.floorView();
        // Entity tracking can briefly retain a player from before a same-dimension transfer.
        return floor.contains(client.player.getX(), client.player.getZ()) && client.level.players().stream()
                .anyMatch(player -> player.getGameProfile().getName().equals(name)
                        && floor.contains(player.getX(), player.getZ()));
    }

    static void connect(ClientGameTestContext context, String address) {
        context.runOnClient(client -> ConnectScreen.startConnecting(new TitleScreen(), client,
                ServerAddress.parseString(address), new ServerData("Liminal dev", address, ServerData.Type.OTHER),
                false, null));
    }

    private static void connectToDedicated(ClientGameTestContext context, String address) {
        connect(context, address);
        try {
            awaitAdventure(context);
            context.waitFor(client -> client.player != null && client.level != null
                    && client.level.getBlockState(client.player.blockPosition().below())
                            .equals(LiminalBlocks.state(Surface.ARRIVAL)), 600);
            context.runOnClient(client -> client.gui.getChat().clearMessages(false));
            context.waitTicks(20);
            context.takeScreenshot("waterbucket-liminal-dedicated");
        } finally {
            context.runOnClient(client -> {
                if (client.getConnection() != null) client.disconnect(new TitleScreen());
            });
        }
        context.waitFor(client -> client.level == null && client.getConnection() == null);
    }

    private static String teleportCommand(double x, double z) {
        return String.format(Locale.ROOT, "execute as @a in waterbucket_liminal:complex run tp @s %.1f %d %.1f",
                x, Pocket.BASE_Y + 1, z);
    }

    private static void awaitAdventure(ClientGameTestContext context) {
        context.waitFor(client -> client.player != null && client.level != null
                && client.level.dimension().equals(ComplexDimension.KEY)
                && client.player.getX() >= 1024
                && client.gameMode.getPlayerMode() == GameType.ADVENTURE, 1_200);
    }

    private static void awaitCheckpoint(ClientGameTestContext context, double x, double z) {
        context.waitFor(client -> client.player != null
                && Math.abs(client.player.getX() - x) < 1 && Math.abs(client.player.getZ() - z) < 1, 600);
    }
}
