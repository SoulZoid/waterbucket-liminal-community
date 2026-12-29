package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.RoomTemplate;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.generation.VisualStage;
import java.util.Comparator;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;

final class VisualTour {
    private static final long SEED = 719;
    private static final Architect ARCHITECT = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT);

    private VisualTour() {}

    static void capture(ClientGameTestContext context) {
        context.runOnClient(client -> {
            client.options.simulationDistance().set(5);
            client.options.renderDistance().set(4);
        });
        try (var session = context.worldBuilder().create()) {
            waitForFloor(context, null);
            command(session, "liminal end");
            context.waitFor(client -> client.player != null && Math.abs(client.player.getX()) < 3, 400);
            context.waitTicks(160);
            command(session, "liminal dev start " + SEED);
            Pocket pocket = new Pocket(0, 0);
            waitForFloor(context, pocket);
            settle(context, session);
            context.takeScreenshot("liminal-after-seed719-depth000-arrival");
            for (int depth : new int[]{1, 10, 25, 50, 100}) {
                command(session, "liminal dev depth " + depth);
                pocket = pocket.opposite();
                waitForFloor(context, pocket);
                settle(context, session);
                FloorPlan floor = ARCHITECT.generate(SEED, depth, null, null);
                String label = String.format(Locale.ROOT, "liminal-depth%03d", depth);
                recordRoom(context, session, floor, pocket, label);
                if (depth != 10) {
                    recordDetail(context, session, floor, pocket, label);
                }
                recordArrival(context, session, floor, pocket, label);
            }
        }
    }

    private static void recordRoom(ClientGameTestContext context, TestSingleplayerContext session,
                                   FloorPlan floor, Pocket pocket, String label) {
        Blueprint blueprint = Blueprint.of(floor);
        var room = floor.rooms().stream().filter(candidate -> candidate.id() != floor.exit())
                .max(Comparator.comparingInt(candidate -> importance(floor, candidate))).orElseThrow();
        int x = room.x() + 1;
        int z = room.z() + 1;
        if (!walkable(blueprint, x, z)) {
            x = room.x();
            z = room.z();
        }
        double targetX = room.left() + 3;
        double targetZ = room.north() + 2.7;
        if (floor.depth() >= 72) {
            boolean facade = room.hasFacade();
            targetX = facade ? room.left() + 3.5 : room.right() - 1.3;
            targetZ = facade ? room.north() + 3.7 : room.south() - 2.1;
            z = facade ? room.z() + 2 : room.z() - 2;
            x = facade ? room.x() + 2 : room.x() - 2;
            if (!walkable(blueprint, x, z)) {
                x = room.x();
                z = room.z();
            }
        }
        view(context, session, pocket, x, z, targetX, targetZ, floor.depth() >= 72 ? -15 : 4);
        context.takeScreenshot(label + "-room");
    }

    private static void recordDetail(ClientGameTestContext context, TestSingleplayerContext session,
                                     FloorPlan floor, Pocket pocket, String label) {
        RoomTemplate template = switch (floor.depth()) {
            case 1 -> RoomTemplate.OPEN_OFFICE;
            case 25 -> RoomTemplate.RECORDS;
            case 50 -> RoomTemplate.GUEST_ROOM;
            case 100 -> RoomTemplate.HOTEL_LOBBY;
            default -> throw new IllegalArgumentException("No detail composition for depth " + floor.depth());
        };
        Blueprint blueprint = Blueprint.of(floor);
        var room = floor.rooms().stream().filter(candidate -> candidate.template() == template)
                .max(Comparator.comparingInt(candidate -> importance(floor, candidate))).orElseThrow();
        double targetX = room.left() + 2.7;
        double targetZ = room.north() + 2.9;
        if (floor.depth() == 100) {
            targetX = room.right() - 2;
            targetZ = room.south() - 3;
        }
        if (floor.depth() == 25) {
            targetX = room.right() - 1.5;
            targetZ = room.south() - 1.5;
        }
        final double centerX = targetX;
        final double centerZ = targetZ;
        boolean fromNorth = floor.depth() == 25;
        CameraCell closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (int x = room.left() + 1; x < room.right(); x++) {
            for (int z = room.north() + 2; z < room.south(); z++) {
                if (!walkable(blueprint, x, z)) continue;
                double squared = Math.pow(x + .5 - centerX, 2) + Math.pow(z + .5 - centerZ, 2);
                boolean inFront = fromNorth ? z + .5 < centerZ : z + .5 > centerZ;
                if (inFront && squared >= 6 && squared < distance) {
                    closest = new CameraCell(x, z);
                    distance = squared;
                }
            }
        }
        if (closest == null) throw new IllegalStateException("No safe camera position near the detail");
        int pitch = floor.depth() == 100 ? -11 : floor.depth() == 25 ? 2 : 10;
        view(context, session, pocket, closest.x(), closest.z(), targetX, targetZ, pitch);
        context.takeScreenshot(label + "-detail");
    }

    private record CameraCell(int x, int z) {}

    private static void recordArrival(ClientGameTestContext context, TestSingleplayerContext session,
                                      FloorPlan floor, Pocket pocket, String label) {
        var arrival = floor.rooms().get(floor.entry());
        var passage = floor.passages().stream().filter(edge -> edge.connects(arrival.id())).findFirst().orElseThrow();
        var next = floor.rooms().get(passage.other(arrival.id()));
        view(context, session, pocket, arrival.x(), arrival.z(), next.x(), next.z(), 0);
        context.takeScreenshot(label + "-arrival");
    }

    private static int importance(FloorPlan plan, FloorPlan.Room room) {
        int detail = switch (room.template()) {
            case OPEN_OFFICE, HOTEL_LOBBY -> 180;
            case RECORDS, GUEST_LOUNGE, GUEST_ROOM, RECEPTION -> 135;
            case ARRIVAL -> 110;
            default -> 60;
        };
        if (plan.depth() >= 72 && room.stage() == VisualStage.INVERTED) {
            detail += 250 + room.height() * 5;
            if (room.hasFacade()) detail += 200;
        }
        if (plan.depth() >= 30 && plan.depth() < 72 && room.stage() == VisualStage.SERVICE) detail += 160;
        return detail;
    }

    private static boolean walkable(Blueprint blueprint, int x, int z) {
        return blueprint.get(x, 1, z).clearLane() && blueprint.get(x, 2, z).clearLane();
    }

    private static void view(ClientGameTestContext context, TestSingleplayerContext session, Pocket pocket,
                             int x, int z, double targetX, double targetZ, int pitch) {
        double yaw = Math.toDegrees(Math.atan2(x - targetX, targetZ - z));
        session.getServer().runCommand(String.format(Locale.ROOT,
                "execute as @a in waterbucket_liminal:complex run tp @s %.1f %d %.1f %.2f %d",
                pocket.x() + x + .5, Pocket.BASE_Y + 1, pocket.z() + z + .5, yaw, pitch));
        context.waitFor(client -> client.player != null
                && Math.abs(client.player.getX() - (pocket.x() + x + .5)) < .2
                && Math.abs(client.player.getZ() - (pocket.z() + z + .5)) < .2, 500);
        // The position packet precedes the chunk-loading screen. Assert the camera
        // has settled after that screen closes so captures cannot show old terrain.
        context.waitTicks(12);
        context.waitFor(client -> client.screen == null, 1_200);
        waitForScene(context, session);
        context.waitTicks(10);
        context.waitFor(client -> client.screen == null && client.player != null
                && Math.abs(client.player.getX() - (pocket.x() + x + .5)) < .2
                && Math.abs(client.player.getZ() - (pocket.z() + z + .5)) < .2
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(client.player.getYRot() - yaw)) < 2, 600);
    }

    private static void waitForFloor(ClientGameTestContext context, Pocket pocket) {
        context.waitFor(client -> client.player != null && client.level != null
                && client.level.dimension().equals(ComplexDimension.KEY)
                && client.player.getX() >= 1024
                && (pocket == null || pocket.contains(client.player.getX(), client.player.getY(), client.player.getZ()))
                && client.level.getBlockState(client.player.blockPosition().below())
                        .is(LiminalBlocks.state(Surface.ARRIVAL).getBlock()), 1_200);
    }

    private static void settle(ClientGameTestContext context, TestSingleplayerContext session) {
        context.waitFor(client -> client.screen == null, 1_200);
        waitForScene(context, session);
        context.runOnClient(client -> client.gui.getChat().clearMessages(false));
        context.waitTicks(80);
    }

    private static void command(TestSingleplayerContext session, String text) {
        session.getServer().runCommand("execute as @a run " + text);
    }

    private static void waitForScene(ClientGameTestContext context, TestSingleplayerContext session) {
        context.waitFor(VisualTour::cameraChunksLoaded, 1_200);
        session.getClientWorld().waitForChunksRender(false, 1_200);
    }

    private static boolean cameraChunksLoaded(Minecraft client) {
        if (client.player == null || client.level == null) return false;
        var center = client.player.chunkPosition();
        // The view-distance square includes corner chunks Minecraft can omit.
        for (int z = -2; z <= 2; z++) {
            for (int x = -2; x <= 2; x++) {
                if (!client.level.hasChunk(center.x + x, center.z + z)) return false;
            }
        }
        return true;
    }
}
