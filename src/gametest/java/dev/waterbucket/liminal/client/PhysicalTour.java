package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.HandlingAnimation;
import dev.waterbucket.liminal.client.equipment.CarryCamera;
import dev.waterbucket.liminal.client.equipment.PhysicalClient;
import dev.waterbucket.liminal.client.equipment.PhysicalScreen;
import dev.waterbucket.liminal.client.equipment.PhysicalTestInspection;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.foundation.Drawer;
import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.foundation.OfficeDoor;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.Facing;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.interaction.FieldTarget;
import dev.waterbucket.liminal.generation.FoundryGreybox;
import dev.waterbucket.liminal.generation.OfficeObjective;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class PhysicalTour {
    private final ClientGameTestContext context;
    private final Path root = Path.of(System.getProperty("waterbucket_liminal.physical_tour"));
    private final String role = System.getProperty("waterbucket_liminal.group_role");
    private final boolean leader = role.equals("Leader");
    private final String peer = leader ? "Guest" : "Leader";
    private final String address = System.getProperty("waterbucket_liminal.smoke_address");

    PhysicalTour(ClientGameTestContext context) { this.context = context; }

    private void signal(String name) {
        try {
            Files.writeString(root.resolve(role + name), "ok");
            System.out.println("PHYSICAL " + role + " " + name);
        } catch (java.io.IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    private void await(String name) {
        context.waitFor(client -> Files.exists(root.resolve(peer + name)), 3600);
    }

    private void together(String name) {
        signal(name);
        await(name);
    }

    private void see(boolean self, int slot, int type) {
        context.waitFor(client -> {
            if (client.level == null || client.player == null) return false;
            var player = self ? client.player : client.level.players().stream()
                    .filter(p -> p.getGameProfile().getName().equals("Liminal" + peer)).findFirst().orElse(null);
            if (player == null) return false;
            var slots = PhysicalClient.slots(player.getId());
            return slots != null && slots[slot] == type;
        }, 600);
    }

    private void reconnect() {
        context.runOnClient(client -> {
            client.getConnection().getConnection().disconnect(Component.literal("Equipment test reconnect"));
            client.disconnect(new TitleScreen());
        });
        context.waitFor(client -> client.level == null && client.getConnection() == null, 300);
        context.waitTicks(25);
        ExpeditionClientTest.connect(context, address);
    }

    private void move(int from, int to) {
        context.runOnClient(client -> PhysicalClient.move(from, to));
    }

    private void shot(String label) {
        context.waitTicks(12);
        context.takeScreenshot(role + "-" + label);
    }

    private void openCarry() {
        context.getInput().pressKey(GLFW.GLFW_KEY_E);
        context.waitFor(client -> client.screen instanceof PhysicalScreen, 60);
    }

    private void closeCarry() {
        context.getInput().pressKey(GLFW.GLFW_KEY_E);
        context.waitFor(client -> client.screen == null, 60);
    }

    private void cursorAt(int slot) { cursorAt(context, slot); }

    static void cursorAt(ClientGameTestContext context, int slot) {
        var position = context.computeOnClient(client -> {
            var screen = (PhysicalScreen) client.screen;
            var point = screen.slotCenter(slot);
            if (point == null) throw new AssertionError("Missing carry slot " + slot);
            var window = client.getWindow();
            return new Vec3(point.x * (double) window.getScreenWidth() / screen.width,
                    point.y * (double) window.getScreenHeight() / screen.height, 0);
        });
        context.getInput().setCursorPos(position.x, position.y);
    }

    private void clickSlot(int slot, int button) {
        cursorAt(slot);
        context.getInput().pressMouse(button);
    }

    private void dragSlot(int source, int destination) {
        cursorAt(source);
        context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        try {
            context.waitTicks(4);
            cursorAt(destination);
            context.waitTicks(4);
        } finally {
            context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }
    }

    private void verifyCarryInputs() {
        context.waitFor(client -> ((PhysicalScreen) client.screen).slotCenter(5) != null, 120);
        if (context.computeOnClient(client -> ((PhysicalScreen) client.screen).slotCenter(6) != null)) {
            throw new AssertionError("Carry opened backpack pockets without inspection");
        }
        var initial = context.computeOnClient(client -> PhysicalTestInspection.read(client.player.getId()));
        clickSlot(4, 0);
        context.getInput().moveCursor(-84, 42);
        shot("cursor");
        clickSlot(4, 1);
        clickSlot(0, 0);
        clickSlot(5, 0);
        context.waitTicks(12);
        var rejected = context.computeOnClient(client -> PhysicalTestInspection.read(client.player.getId()));
        if (initial.revision() != rejected.revision() || !java.util.Arrays.equals(initial.ids(), rejected.ids())) {
            throw new AssertionError("Cancel or incompatible transfer modified the kit");
        }
        clickSlot(5, 1);
        context.waitFor(client -> ((PhysicalScreen) client.screen).slotCenter(6) != null, 120);
        shot("backpack");
        cursorAt(4);
        context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        try {
            // A small cursor motion during a click does not commit a drag.
            context.getInput().moveCursor(1, 0);
            context.waitTick();
        } finally {
            context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }
        clickSlot(1, 0);
        see(true, 1, 1);
        dragSlot(1, 4);
        see(true, 4, 1);
        dragSlot(2, 6);
        see(true, 6, 3);
        dragSlot(6, 2);
        see(true, 2, 3);
        clickSlot(4, 1);
        context.waitFor(client -> client.screen != null && client.screen.getClass().getSimpleName().equals("PhotoGallery"), 60);
        context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
        context.waitFor(client -> client.screen instanceof PhysicalScreen, 60);
    }

    private void verifyScaledCarry(int width, int height, int scale, String label) {
        context.runOnClient(client -> {
            client.options.guiScale().set(scale);
            client.getWindow().setWindowed(width, height);
        });
        context.waitTicks(12);
        context.runOnClient(client -> {
            var window = client.getWindow();
            int[] framebufferWidth = new int[1];
            int[] framebufferHeight = new int[1];
            GLFW.glfwGetFramebufferSize(window.getWindow(), framebufferWidth, framebufferHeight);
            window.setWidth(framebufferWidth[0]);
            window.setHeight(framebufferHeight[0]);
            client.resizeDisplay();
        });
        context.waitFor(client -> client.getMainRenderTarget().width == width
                && client.getMainRenderTarget().height == height, 100);
        context.waitFor(client -> ((PhysicalScreen) client.screen).slotCenter(5) != null, 100);
        context.runOnClient(client -> {
            var screen = (PhysicalScreen) client.screen;
            for (int i = 0; i < 6; i++) {
                var a = screen.slotCenter(i);
                if (a.x < 10 || a.y < 10 || a.x > screen.width - 10 || a.y > screen.height - 10) {
                    throw new AssertionError("Carry control outside the screen at GUI scale " + scale);
                }
                for (int j = 0; j < i; j++) {
                    var b = screen.slotCenter(j);
                    if (Math.abs(a.x - b.x) < 20 && Math.abs(a.y - b.y) < 20) {
                        throw new AssertionError("Overlapping Carry slots at GUI scale " + scale);
                    }
                }
            }
        });
        shot(label);
    }

    private void verifyCollisionTrajectory() {
        for (int tick = 0; tick < 26; tick++) {
            context.waitTick();
            context.runOnClient(client -> {
                var eye = client.player.getEyePosition();
                var camera = client.gameRenderer.getMainCamera().getPosition();
                if (camera.distanceToSqr(eye) > 0.01 && client.level.clip(new ClipContext(eye, camera,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player)).getType() != HitResult.Type.MISS) {
                    throw new AssertionError("Carry camera crossed an obstruction");
                }
            });
        }
    }

    private void exerciseCarry() {
        context.runOnClient(client -> client.options.hideGui = false);
        signal("carry-start");
        var initialRotation = context.computeOnClient(client -> new Vec3(client.player.getXRot(), client.player.getYRot(), 0));
        openCarry();
        context.waitTicks(6);
        closeCarry();
        context.waitTicks(4);
        openCarry();
        context.waitTicks(26);
        context.waitFor(client -> CarryCamera.progress() >= .99f, 160);
        var displacement = context.computeOnClient(client -> client.player.getEyePosition()
                .distanceTo(client.gameRenderer.getMainCamera().getPosition()));
        if (displacement < .48) throw new AssertionError("Open area did not permit the Carry orbit");
        System.out.printf(java.util.Locale.ROOT, "CARRY settled camera offset %.2f blocks%n", displacement);
        shot("inventory");
        ExpeditionClientTest.measureFrameTime(context, "CARRY_INVENTORY");
        var settledRotation = context.computeOnClient(client -> new Vec3(client.player.getXRot(), client.player.getYRot(), 0));
        if (!initialRotation.equals(settledRotation)) throw new AssertionError("Carry changed the player's aim");
        verifyCarryInputs();
        int oldScale = context.computeOnClient(client -> client.options.guiScale().get());
        int oldWidth = context.computeOnClient(client -> client.getMainRenderTarget().width);
        int oldHeight = context.computeOnClient(client -> client.getMainRenderTarget().height);
        verifyScaledCarry(960, 540, 2, "inventory-wide-scale2");
        verifyScaledCarry(800, 600, 3, "inventory-4x3-scale3");
        verifyScaledCarry(oldWidth, oldHeight, oldScale, "inventory-default");
        closeCarry();
        context.waitTicks(26);

        signal("collision-start");
        context.waitFor(client -> Files.exists(root.resolve("carry-barriers")), 600);
        context.waitTicks(15);
        openCarry();
        verifyCollisionTrajectory();
        shot("collision");
        closeCarry();
        context.waitTicks(26);
        signal("collision-end");
        context.waitFor(client -> Files.exists(root.resolve("carry-clear")), 600);
        context.waitTicks(15);

        openCarry();
        context.waitTicks(26);
        var originalId = context.computeOnClient(client -> PhysicalTestInspection.read(client.player.getId()).ids()[0]);
        clickSlot(0, 0);
        clickSlot(3, 0);
        context.waitFor(client -> HandlingAnimation.active(client.player.getId()), 80);
        signal("damage-ready");
        context.waitFor(client -> client.screen == null, 120);
        context.waitTicks(30);
        var currentId = context.computeOnClient(client -> PhysicalTestInspection.read(client.player.getId()).ids()[0]);
        if (!originalId.equals(currentId)) throw new AssertionError("Damage committed a pending transfer");
        if (context.computeOnClient(client -> client.gameRenderer.getMainCamera().isDetached())) {
            throw new AssertionError("Damage left the camera detached");
        }
        signal("damage-closed");
        context.runOnClient(client -> client.options.hideGui = true);
    }

    private void demonstrateCarry() {
        context.runOnClient(client -> {
            client.options.hideGui = false;
            client.gui.getChat().clearMessages(false);
        });
        long started = System.nanoTime();
        signal("demo-start");
        context.waitTicks(30);
        openCarry();
        context.waitTicks(65);
        clickSlot(4, 0);
        context.getInput().moveCursor(-62, 19);
        context.waitTicks(48);
        clickSlot(1, 0);
        see(true, 1, 1);
        context.waitTicks(65);
        dragSlot(1, 4);
        see(true, 4, 1);
        context.waitTicks(54);
        clickSlot(5, 1);
        context.waitTicks(70);
        dragSlot(2, 6);
        see(true, 6, 3);
        context.waitTicks(52);
        dragSlot(6, 2);
        see(true, 2, 3);
        context.waitTicks(42);
        clickSlot(5, 1);
        context.waitTicks(55);
        closeCarry();
        context.waitTicks(55);
        openCarry();
        context.waitTicks(65);
        clickSlot(0, 0);
        context.getInput().moveCursor(64, 22);
        context.waitTicks(60);
        clickSlot(0, 1);
        context.waitTicks(48);
        closeCarry();
        context.waitFor(client -> System.nanoTime() - started >= 64_000_000_000L, 2000);
        signal("demo-end");
        context.runOnClient(client -> client.options.hideGui = true);
    }

    private void passCell() {
        var before = context.computeOnClient(client -> PhysicalTestInspection.read(client.player.getId()).ids());
        if (leader) move(0, 3);
        else move(2, 0);
        see(true, 0, leader ? -1 : 3);
        together("handsPrepared");
        context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
        try {
            context.waitTicks(10);
            for (int pass = 0; pass < 2; pass++) {
                targetKey(FieldTarget.Kind.TEAMMATE);
                together("facing" + pass);
                context.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                try {
                    boolean receiving = (pass == 0) == leader;
                    see(true, 0, receiving ? 3 : -1);
                    see(false, 0, receiving ? -1 : 3);
                } finally {
                    context.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                }
                context.waitTicks(12);
                together("passed" + pass);
            }
        } finally {
            context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
        }
        if (leader) move(3, 0);
        else move(0, 2);
        see(true, 0, 0);
        var after = context.computeOnClient(client -> PhysicalTestInspection.read(client.player.getId()).ids());
        if (!java.util.Arrays.equals(before, after)) throw new AssertionError("Handoff changed item identities");
        together("cellReturned");
    }

    private void raceDrawer() {
        context.waitFor(client -> FieldEquipment.floorView().seed() == 722 && client.player != null
                && client.player.getX() > 1024, 3600);
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        var floor = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT)
                .commercialOffice(722, 0, null, null, view.geometry());
        var print = floor.rooms().stream().filter(r -> r.template() == RoomTemplate.PRINT_ROOM)
                .findFirst().orElseThrow();
        var anchor = new BlockPos(view.originX() + print.left() + 4, Pocket.BASE_Y + 1,
                view.originZ() + print.north() + 2);
        // Inspect the actual shared cabinet snapshot after the server places both clients.
        System.out.println("PRINT_ANCHOR " + anchor.getX() + " " + anchor.getY() + " " + anchor.getZ());
        together("print");
        syncDoor(floor.architecture().primary(print.id()), view.originX(), view.originZ());
        context.waitFor(client -> client.level.hasChunkAt(anchor)
                && stocked(client, anchor) != null, 900);
        var cabinet = context.computeOnClient(client -> stocked(client, anchor));
        int row = DrawerLoot.present(cabinet, 1) ? 1 : 2;
        // Full stroke ends at .687 + .45. Leave a player radius and the entire
        // .20 teleport tolerance clear, even when the other client displaces us.
        var stand = cabinet.transform(.23 + (leader ? -.34 : .34), 0, 1.72);
        System.out.println("DRAWER_STAND " + stand.x + " " + stand.y + " " + stand.z);
        together("stocked");
        context.waitFor(client -> client.player.position().distanceToSqr(stand) < .04, 600);
        var pos = cabinet.anchor();
        // A stale view of the other player can displace the local player after teleport confirmation.
        together("positioned");
        context.waitTicks(18);
        var handle = cabinet.transform(.23, Drawer.base(cabinet, row) + .15, .658);
        LiftVisualTour.look(context, handle);
        context.waitTicks(15);
        context.runOnClient(client -> {
            if (client.player.position().distanceToSqr(stand) >= .04)
                throw new AssertionError("Player displaced into drawer approach: " + client.player.position());
            var hit = client.player.pick(client.player.blockInteractionRange(), 1, false);
            System.out.println("DRAWER_RAY " + client.player.position() + " aim=" + handle + " hit=" + hit.getLocation());
        });
        var pull = targetKey(FieldTarget.Kind.DRAWER);
        together("pull");
        ExpeditionClientTest.requestPrimary(context, pull);
        context.waitFor(client -> SharedFurniture.at(client.level, pos).stream()
                .anyMatch(piece -> piece.id().equals(cabinet.id()) && Drawer.row(piece) == row
                        && !Drawer.moving(piece) && Drawer.extension(piece) > .44), 300);
        var open = context.computeOnClient(client -> stocked(client, anchor));
        LiftVisualTour.look(context, DrawerLoot.center(open, row));
        context.waitTicks(15);
        var cell = targetKey(FieldTarget.Kind.CELL);
        shot("shared-tray");
        together("take");
        ExpeditionClientTest.requestPrimary(context, cell);
        context.waitFor(client -> SharedFurniture.at(client.level, pos).stream()
                .anyMatch(piece -> piece.id().equals(cabinet.id()) && !DrawerLoot.present(piece, row)), 300);
        context.waitTicks(12);
        ExpeditionClientTest.requestPrimary(context, cell);
        context.waitTicks(15);
        shot("shared-tray-empty");
        together("replayed");
        context.waitFor(client -> Files.exists(root.resolve("checked")), 600);
        context.runOnClient(client -> client.disconnect(new TitleScreen()));
    }

    private void syncDoor(OfficeArchitecture.Port port, int originX, int originZ) {
        double x = originX + port.x() + 1;
        double y = Pocket.BASE_Y + 1;
        double z = originZ + port.z() + .5;
        int outward = port.outward() == Facing.NORTH ? -1 : 1;
        var cell = BlockPos.containing(x, y + 1, z);
        double standX = leader ? x : x + 1.45;
        double standZ = z + outward * 1.7;
        System.out.printf(java.util.Locale.ROOT, "DOOR_STAND %f %f %f%n", standX, y, standZ);
        together("door-coordinates");
        context.waitFor(client -> client.player.position().distanceToSqr(standX, y, standZ) < .10
                && officeDoor(client, cell) != null, 900);
        var door = context.computeOnClient(client -> officeDoor(client, cell));
        var lane = new AABB(x - .21, y + .1, z - .25, x + .21, y + 1.65, z + .25);
        together("door-staged");
        if (leader) CommercialOfficeTour.operate(context, door, false);
        context.waitFor(client -> {
            var current = officeDoor(client, cell);
            return current != null && door.id().equals(current.id()) && !OfficeDoor.intermediate(current)
                    && !SharedFurniture.isOpenOfficeDoor(current)
                    && client.level.getBlockCollisions(null, lane).iterator().hasNext();
        }, 280);
        together("door-closed");
        if (leader) {
            LiftVisualTour.look(context, new Vec3(x, context.computeOnClient(client -> client.player.getEyeY()), z));
            context.getInput().holdKey(GLFW.GLFW_KEY_W);
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_CONTROL);
        }
        try {
            context.waitFor(client -> {
                var current = officeDoor(client, cell);
                return current != null && door.id().equals(current.id()) && SharedFurniture.isOpenOfficeDoor(current)
                        && !client.level.getBlockCollisions(null, lane).iterator().hasNext();
            }, 280);
        } finally {
            if (leader) {
                context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_CONTROL);
                context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            }
        }
        together("door-open");
    }

    private static FurnitureInstance officeDoor(net.minecraft.client.Minecraft client, BlockPos cell) {
        return SharedFurniture.at(client.level, cell).stream()
                .filter(SharedFurniture::isOperableOfficeDoor).findFirst().orElse(null);
    }

    private static FurnitureInstance stocked(net.minecraft.client.Minecraft client, BlockPos anchor) {
        for (int i = 0; i < 3; i++) {
            for (var cabinet : SharedFurniture.at(client.level, anchor.east(i))) {
                if (Drawer.count(cabinet) == 2 && (DrawerLoot.present(cabinet, 1)
                        || DrawerLoot.present(cabinet, 2))) return cabinet;
            }
        }
        return null;
    }

    private FieldTarget.Key targetKey(FieldTarget.Kind kind) {
        context.waitFor(client -> FieldEquipment.target(client) != null
                && FieldEquipment.target(client).kind() == kind, 180);
        return context.computeOnClient(client -> FieldEquipment.target(client).key());
    }

    void play() {
        context.runOnClient(client -> {
            client.options.hideGui = true;
            client.options.renderDistance().set(4);
        });
        ExpeditionClientTest.connect(context, address);
        context.waitFor(client -> client.player != null && client.screen == null, 1800);
        signal("online");
        if (Boolean.getBoolean("waterbucket_liminal.public_party_test")) {
            context.waitFor(client -> Files.exists(root.resolve("party-finished")), 3600);
            context.runOnClient(client -> client.disconnect(new TitleScreen()));
            context.waitFor(client -> client.level == null && client.getConnection() == null, 300);
            return;
        }
        if (Boolean.getBoolean("waterbucket_liminal.drawer_race")) {
            raceDrawer();
            return;
        }
        context.waitFor(client -> FieldEquipment.floorView() != null && FieldEquipment.floorView().seed() == 719
                && client.player != null && client.player.getX() > 1024, 2400);
        see(leader, 5, 4);
        together("ready");
        context.waitFor(client -> Files.exists(root.resolve("placed")), 1200);
        context.waitTicks(35);
        shot("front");
        ExpeditionClientTest.measureFrameTime(context, "EQUIPMENT_" + role);
        if (leader) {
            context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
            shot("third-person");
            ExpeditionClientTest.measureFrameTime(context, "EQUIPMENT_TwoPlayers");
            context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            LiftVisualTour.look(context, new Vec3(1046, 50.6, 1040.5));
            context.waitTicks(18);
            exerciseCarry();
            if (!Boolean.getBoolean("waterbucket_liminal.skip_carry_demo")) demonstrateCarry();
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_CONTROL);
            context.getInput().holdKey(GLFW.GLFW_KEY_W);
            context.waitTicks(7);
            System.out.println("SPRINT " + context.computeOnClient(client -> client.player.isSprinting()));
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_CONTROL);
            OfficeTour.walk(context, 1040.5, 1040.5);
            LiftVisualTour.look(context, new Vec3(1040.5, 50.6, 1037.3));
            context.getInput().holdKey(GLFW.GLFW_KEY_W);
            context.waitTicks(2);
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            context.waitTicks(14);
            together("handoffStart");
            move(4, 1);
        } else {
            together("handoffStart");
            context.waitFor(client -> client.level.players().stream()
                    .anyMatch(player -> player.getGameProfile().getName().equals("Liminal" + peer)
                            && HandlingAnimation.active(player.getId())), 600);
            context.takeScreenshot(role + "-synchronized-handling");
        }
        see(leader, 1, 1);
        shot("both-hands");
        together("hands");
        if (leader) move(0, 3);
        see(leader, 3, 0);
        shot("belt");
        together("belt");
        if (leader) {
            move(1, 4);
            see(true, 4, 1);
            move(2, 6);
            see(true, 6, 3);
            context.getInput().holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            context.waitTicks(45);
            context.getInput().releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            context.waitTicks(10);
            move(5, -1);
        } else {
            see(false, 4, 1);
            context.waitTicks(10);
            shot("crouch");
        }
        see(leader, 5, -1);
        shot("dropped");
        if (leader) {
            OfficeTour.walk(context, 1042, 1040.5);
            LiftVisualTour.look(context, new Vec3(1040.5, 49.1, 1040.5));
            shot("ground");
            signal("clear");
        } else {
            await("clear");
            OfficeTour.walk(context, 1040.5, 1039.5);
            move(-1, -1);
            see(true, 6, 3);
        }
        see(!leader, 5, 4);
        shot("transfer");
        together("pack");
        if (leader) {
            reconnect();
            see(true, 3, 0);
            see(false, 5, 4);
            signal("reconnected");
        } else {
            await("reconnected");
            see(false, 3, 0);
        }
        together("resume");
        // Reconnect the actual carrier too. The observer should see the same
        // pack on the new player entity, and the carrier should retain cargo.
        if (!leader) {
            reconnect();
            see(true, 5, 4);
            see(true, 6, 3);
            signal("carrierBack");
        } else {
            await("carrierBack");
            see(false, 5, 4);
        }
        together("carrierVerified");
        if (leader) move(3, 1);
        see(leader, 1, 0);
        together("offhand");
        if (leader) {
            move(1, -2);
            context.waitFor(client -> Atmosphere.status().beam(), 120);
            shot("secondary-light");
        }
        // First-use shader compilation and screenshot encoding are local work.
        // Only start the peer replication assertion after the owner can send the move.
        together("beamCaptured");
        if (leader) move(1, 3);
        see(leader, 3, 0);
        together("lift");
        context.waitFor(client -> Files.exists(root.resolve("stand")), 600);
        context.waitTicks(30);
        var pocket = new Pocket(0, 0);
        var plan = FoundryGreybox.plan(719, 0);
        if (leader) {
            var call = plan.objective().landingControl(plan, OfficeObjective.Control.CALL);
            var block = new BlockPos(pocket.x() + call.x(), Pocket.BASE_Y + call.y(), pocket.z() + call.z());
            LiftVisualTour.click(context, block, new Vec3(block.getX() + .5, block.getY() + .224, block.getZ() + .95));
        }
        context.waitFor(client -> LiftFurniture.open(client.level, plan, pocket, 0), 600);
        if (leader) {
            OfficeTour.walk(context, 1039.55, 1042.35);
            OfficeTour.walk(context, 1039.55, 1046);
        } else {
            OfficeTour.walk(context, 1040.45, 1047);
        }
        together("boarded");
        if (leader) LiftVisualTour.pressTravel(context, plan, pocket);
        context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival(), 1800);
        see(!leader, 5, 4);
        see(leader, 3, 0);
        shot("changed-environment");
        together("arrived");
        if (leader) move(3, 0);
        see(leader, 0, 0);
        together("redistribute");
        context.waitFor(client -> Files.exists(root.resolve("reset")), 600);
        context.waitTicks(20);
        if (leader) move(4, 1);
        see(leader, 1, 1);
        shot("second-floor");
        together("second");
        if (leader) move(1, 4);
        see(leader, 4, 1);
        passCell();
        if (!leader) move(2, -1);
        see(!leader, 2, -1);
        together("compete");
        move(-1, -1);
        context.waitTicks(35);
        together("claimed");
        if (leader) {
            context.waitFor(client -> Files.exists(root.resolve("death")), 600);
            context.waitTicks(18);
            move(-1, -1);
            see(true, 5, 4);
            see(true, 6, 3);
            shot("recovered");
            signal("rescued");
        } else {
            await("rescued");
        }
        together("verified");
        context.waitTicks(30);
        context.runOnClient(client -> client.disconnect(new TitleScreen()));
    }
}
