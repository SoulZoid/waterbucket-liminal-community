package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.foundation.OfficeDoor;
import dev.waterbucket.liminal.foundation.OfficeFurniture;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.generation.OfficeObjective;
import dev.waterbucket.liminal.interaction.FieldTarget;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Dedicated-server split and recall tour. Both clients operate the same controls as a player. */
final class SharedLiftTour {
    private static final int Y = Pocket.BASE_Y + 1;
    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private SharedLiftTour() {}

    static void split(ClientGameTestContext context, boolean ahead, String peer, FloorPlan floor, Pocket pocket) {
        var rendezvous = Path.of(System.getProperty("waterbucket_liminal.shared_lift_fixture"));
        var lift = LiftLayout.at(floor, LiftLayout.landing(floor));
        double x = pocket.x() + lift.x() + 1;
        double z = pocket.z() + lift.z();
        var gate = new Vec3(x - .5, Y + 1.55, z + .54);
        if (ahead) {
            context.waitFor(client -> Files.exists(rendezvous.resolve("observer-ready")), 600);
            walk(context, x - .35, z - 1.7);
            walk(context, x - .35, z + 1.9);
            float health = context.computeOnClient(client -> client.player.getHealth());
            LiftVisualTour.pressTravel(context, floor, pocket);
            LiftVisualTour.look(context, gate);
            Landing landing = arrive(context);
            if (health != context.computeOnClient(client -> client.player.getHealth())) {
                throw new AssertionError("A's injury changed during the trip");
            }
            exit(context, landing);
            Route route = context.computeOnClient(client -> findDoor(client, landing));
            follow(context, route);
            var door = context.computeOnClient(client -> find(client, route));
            if (SharedFurniture.isOpenOfficeDoor(door)) {
                clickDoor(context, route, true);
            }
            clickDoor(context, route, false);
            cross(context, route, route.throughZ);
            write(rendezvous.resolve("door-route"), route.encode());
            System.out.println("SHARED_LIFT_A_DOOR_OPEN " + route.door + " " + landing.pocket);
            context.waitFor(client -> Files.exists(rendezvous.resolve("reunited")), 3600);
            context.waitTicks(30);
            System.out.println("SHARED_LIFT_A_REUNION_OK");
            return;
        }
        var call = floor.objective().landingControl(floor, OfficeObjective.Control.CALL);
        var panel = new BlockPos(pocket.x() + call.x(), Pocket.BASE_Y + call.y(), pocket.z() + call.z());
        var button = new Vec3(panel.getX() + .5, panel.getY() + .224, panel.getZ() + .94);
        walk(context, x - 1.55, z - 2.3);
        LiftVisualTour.look(context, gate);
        context.runOnClient(client -> client.gui.getChat().clearMessages(false));
        System.out.println("SHARED_LIFT_CAPTURE_START " + System.currentTimeMillis());
        write(rendezvous.resolve("observer-ready"), "ready");
        context.waitFor(client -> LiftFurniture.opening(client.level, floor, pocket, floor.exit()) == 0, 1000);
        context.waitFor(client -> {
            var target = FieldEquipment.target(client);
            return target != null && target.kind() == FieldTarget.Kind.LOCKED_DOOR;
        }, 120);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitTicks(7);
        if (!context.computeOnClient(client -> LiftFurniture.opening(client.level, floor, pocket, floor.exit()) == 0
                && Atmosphere.status().depth() == 0)) throw new AssertionError("Unaligned landing gate opened");
        System.out.println("SHARED_LIFT_GATE_LOCKED_OK");
        LiftVisualTour.click(context, panel, button);
        context.waitFor(client -> client.level.getBlockState(panel).getValue(BlockStateProperties.LIT), 120);
        LiftVisualTour.click(context, panel, button);
        System.out.println("SHARED_LIFT_DUPLICATE_CALL_SENT");
        LiftVisualTour.look(context, gate);
        context.waitFor(client -> !seesNear(client, peer), 1600);
        context.waitFor(client -> LiftFurniture.open(client.level, floor, pocket, floor.exit())
                && !client.level.getBlockState(panel).getValue(BlockStateProperties.LIT), 2400);
        if (context.computeOnClient(client -> Atmosphere.status().depth()) != 0) {
            throw new AssertionError("B moved while waiting for the cab");
        }
        System.out.println("SHARED_LIFT_EMPTY_RECALL_OK");
        context.waitTicks(24);
        walk(context, x + .35, z - 1.7);
        walk(context, x + .35, z + 2.85);
        LiftVisualTour.pressTravel(context, floor, pocket);
        LiftVisualTour.look(context, new Vec3(x, Y + 1.45, z + .5));
        Landing landing = arrive(context);
        if (context.computeOnClient(client -> Atmosphere.status().selectedSlot()) != 1) {
            throw new AssertionError("B lost selected equipment");
        }
        exit(context, landing);
        context.waitFor(client -> Files.exists(rendezvous.resolve("door-route")), 2400);
        Route route = Route.decode(read(rendezvous.resolve("door-route")));
        follow(context, route);
        context.waitFor(client -> {
            var door = find(client, route);
            return door != null && SharedFurniture.isOpenOfficeDoor(door);
        }, 180);
        cross(context, route, route.frameZ + Math.copySign(.82, route.throughZ - route.frameZ));
        context.waitFor(client -> seesNear(client, peer), 300);
        write(rendezvous.resolve("reunited"), "verified");
        var eyes = context.computeOnClient(client -> client.level.players().stream()
                .filter(player -> player.getName().getString().equals(peer)).findFirst().orElseThrow().getEyePosition());
        LiftVisualTour.look(context, eyes);
        System.out.println("SHARED_LIFT_B_REUNION_OK " + route.door + " " + landing.pocket);
        context.waitTicks(55);
        System.out.println("SHARED_LIFT_CAPTURE_END " + System.currentTimeMillis());
    }

    private record Landing(FloorPlan floor, Pocket pocket, double center, double gate) {}

    private static Landing arrive(ClientGameTestContext context) {
        context.waitFor(client -> Atmosphere.status().depth() == 1 && FieldEquipment.floorView().depth() == 1, 2400);
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        var floor = new Architect(dev.waterbucket.liminal.corruption.Corruption.DEFAULT,
                dev.waterbucket.liminal.anomaly.AnomalyPolicy.DEFAULT)
                .commercialOffice(view.seed(), view.depth(), null, null, view.geometry());
        var pocket = new Pocket(view.originX() / 1024 - 1, view.originZ() / 1024 - 1);
        var lift = LiftLayout.at(floor, LiftLayout.landing(floor));
        context.waitFor(client -> !Atmosphere.status().liftArrival()
                && LiftFurniture.open(client.level, floor, pocket, LiftLayout.landing(floor)), 2400);
        return new Landing(floor, pocket, view.originX() + lift.x() + 1, view.originZ() + lift.z());
    }

    private static void exit(ClientGameTestContext context, Landing landing) {
        walk(context, landing.center, landing.gate + 1.4);
        walk(context, landing.center, landing.gate - 2);
    }

    private static boolean seesNear(Minecraft client, String peer) {
        return client.level.players().stream().anyMatch(player -> player.getName().getString().equals(peer)
                && player.distanceToSqr(client.player) < 30);
    }

    private record Grid(int x, int z) {
        double worldX() { return x / 2.0; }
        double worldZ() { return z / 2.0; }
        static Grid at(double x, double z) { return new Grid((int) Math.round(x * 2), (int) Math.round(z * 2)); }
    }

    private record Route(UUID door, double doorX, double frameZ, double throughX, double throughZ, List<Grid> path) {
        String encode() {
            var text = new StringBuilder(door + " " + doorX + " " + frameZ + " " + throughX + " " + throughZ);
            for (var step : path) text.append(' ').append(step.x).append(' ').append(step.z);
            return text.toString();
        }

        static Route decode(String encoded) {
            var terms = encoded.split(" ");
            var path = new ArrayList<Grid>();
            for (int i = 5; i < terms.length; i += 2) {
                path.add(new Grid(Integer.parseInt(terms[i]), Integer.parseInt(terms[i + 1])));
            }
            return new Route(UUID.fromString(terms[0]), Double.parseDouble(terms[1]), Double.parseDouble(terms[2]),
                    Double.parseDouble(terms[3]), Double.parseDouble(terms[4]), path);
        }
    }

    private static Route findDoor(Minecraft client, Landing landing) {
        var start = Grid.at(client.player.getX(), client.player.getZ());
        var candidates = OfficeFurniture.plan(landing.floor, Blueprint.of(landing.floor), landing.pocket)
                .values().stream().flatMap(List::stream).distinct().filter(SharedFurniture::isOperableOfficeDoor)
                .filter(door -> door.position().distanceToSqr(client.player.position()) < 45 * 45).toList();
        var ends = new HashMap<Grid, Route>();
        for (var door : candidates) {
            var closed = SharedFurniture.isOpenOfficeDoor(door) ? OfficeDoor.closedPose(door) : door;
            double x = closed.renderBounds().getCenter().x;
            double z = door.components().getDoubleOr("frame_z", 0);
            for (int side : new int[]{-1, 1}) {
                var stand = Grid.at(x, z + side * 1.45);
                if (!clear(client, stand.worldX(), stand.worldZ())) continue;
                double pass = crossingX(client, x, z);
                if (Double.isFinite(pass)) {
                    ends.put(stand, new Route(door.id(), x, z, pass, z - side * 1.45, List.of()));
                }
            }
        }
        var queue = new ArrayDeque<Grid>();
        var parent = new HashMap<Grid, Grid>();
        parent.put(start, start);
        queue.add(start);
        while (!queue.isEmpty()) {
            var at = queue.removeFirst();
            var goal = ends.get(at);
            if (goal != null) {
                var path = new ArrayList<Grid>();
                for (Grid point = at; !point.equals(start); point = parent.get(point)) path.add(point);
                Collections.reverse(path);
                return new Route(goal.door, goal.doorX, goal.frameZ, goal.throughX, goal.throughZ, path);
            }
            for (var step : STEPS) {
                var next = new Grid(at.x + step[0], at.z + step[1]);
                if (parent.containsKey(next) || Math.abs(next.x - start.x) > 90 || Math.abs(next.z - start.z) > 90
                        || !clear(client, next.worldX(), next.worldZ())
                        || !clear(client, (next.worldX() + at.worldX()) / 2, (next.worldZ() + at.worldZ()) / 2)) continue;
                parent.put(next, at);
                queue.addLast(next);
            }
        }
        throw new AssertionError("No walkable route from the landing to an operable office door");
    }

    private static double crossingX(Minecraft client, double center, double z) {
        for (double offset : new double[]{0, .2, -.2, .4, -.4, .6, -.6}) {
            double x = center + offset;
            boolean clear = true;
            for (int step = -7; step <= 7; step++) {
                if (!clear(client, x, z + step * .22)) {
                    clear = false;
                    break;
                }
            }
            if (clear) return x;
        }
        return Double.NaN;
    }

    private static void cross(ClientGameTestContext context, Route route, double endZ) {
        var position = context.computeOnClient(client -> client.player.position());
        walk(context, route.throughX, position.z);
        walk(context, route.throughX, endZ);
    }

    private static boolean clear(Minecraft client, double x, double z) {
        var feet = BlockPos.containing(x, Y, z);
        return client.level.hasChunkAt(feet) && !client.level.getBlockState(feet.below()).isAir()
                && !client.level.getBlockCollisions(null, new AABB(x - .34, Y, z - .34, x + .34, Y + 1.8, z + .34))
                        .iterator().hasNext();
    }

    private static void follow(ClientGameTestContext context, Route route) {
        for (int i = 0; i < route.path.size(); i++) {
            Grid point = route.path.get(i);
            if (i > 0 && i + 1 < route.path.size()) {
                var before = route.path.get(i - 1);
                var after = route.path.get(i + 1);
                if (before.x == after.x || before.z == after.z) continue;
            }
            walk(context, point.worldX(), point.worldZ());
        }
    }

    private static FurnitureInstance find(Minecraft client, Route route) {
        var center = BlockPos.containing(route.doorX, Y + 1, route.frameZ);
        for (var cell : BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))) {
            for (var piece : SharedFurniture.at(client.level, cell)) {
                if (piece.id().equals(route.door)) return piece;
            }
        }
        return null;
    }

    private static void clickDoor(ClientGameTestContext context, Route route, boolean wasOpen) {
        var door = context.computeOnClient(client -> find(client, route));
        var shape = door.model().asset().collision()[0];
        var aim = door.transform((shape[0] + shape[3]) / 2, (shape[1] + shape[4]) / 2, (shape[2] + shape[5]) / 2);
        LiftVisualTour.look(context, new Vec3(aim.x, Y + 1.25, aim.z));
        context.waitTicks(12);
        context.waitFor(client -> {
            var target = FieldEquipment.target(client);
            if (target == null || target.kind() != FieldTarget.Kind.DOOR) return false;
            var hit = FieldTarget.furnitureDoor(client.player, target.block());
            return hit != null && hit.id().equals(route.door);
        }, 120);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitFor(client -> {
            var updated = find(client, route);
            return updated != null && !OfficeDoor.moving(updated) && !OfficeDoor.intermediate(updated)
                    && SharedFurniture.isOpenOfficeDoor(updated) != wasOpen;
        }, 200);
    }

    private static void walk(ClientGameTestContext context, double x, double z) {
        OfficeTour.walk(context, x, z);
    }

    private static void write(Path file, String content) {
        try { Files.writeString(file, content); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }

    private static String read(Path file) {
        try { return Files.readString(file); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }
}
