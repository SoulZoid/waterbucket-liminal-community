package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.foundation.MeridianWorkstation;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

final class MeridianTour {
    private static final Vec3 ORIGIN = MeridianWorkstation.ORIGIN;
    private static final BlockPos CELL = BlockPos.containing(ORIGIN.add(-.3615, .74, -.27));
    private static final String MONITOR = "meridian_m17_crt_optimized";

    private MeridianTour() {}

    static void play(ClientGameTestContext context) {
        context.getInput().resizeWindow(1280, 720);
        TestWorldSave save;
        UUID monitor;
        try (var session = context.worldBuilder().create()) {
            awaitExpedition(context);
            var server = session.getServer();
            server.runCommand("execute as @a run liminal dev foundation workstation");
            context.waitFor(client -> client.level != null && client.level.dimension().equals(Benchmark.KEY)
                    && SharedFurniture.at(client.level, CELL).stream()
                    .anyMatch(member -> member.model().asset().id().equals(MONITOR)), 1200);
            monitor = context.computeOnClient(client -> SharedFurniture.at(client.level, CELL).stream()
                    .filter(member -> member.model().asset().id().equals(MONITOR)).findFirst().orElseThrow().id());
            session.getClientWorld().waitForChunksRender(1200);
            camera(context, ORIGIN.add(0, .53, .05), "meridian-workstation");
            server.runCommand("execute in waterbucket_liminal:benchmark run tp @a 136.45 65 11.22");
            context.waitFor(client -> client.player != null && client.player.getX() < 136.6, 400);
            camera(context, ORIGIN.add(-.1, .82, -.05), "meridian-workstation-detail");

            // Force the client to drop the workstation's chunk, then verify the same IDs in its fresh snapshot.
            server.runCommand("execute in minecraft:overworld run tp @a 0.5 70 0.5");
            context.waitFor(client -> client.level != null
                    && client.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD), 1000);
            server.runCommand("execute in waterbucket_liminal:benchmark run tp @a 137.2 65 12.2");
            context.waitFor(client -> client.level != null && SharedFurniture.at(client.level, CELL).stream()
                    .anyMatch(member -> member.id().equals(monitor)), 1200);
            save = session.getWorldSave();
        }
        try (var session = save.open()) {
            awaitExpedition(context);
            session.getServer().runCommand("execute as @a run liminal dev foundation workstation");
            context.waitFor(client -> client.level != null && SharedFurniture.at(client.level, CELL).stream()
                    .anyMatch(member -> member.id().equals(monitor)), 1200);
            session.getServer().runOnServer(server -> SharedFurniture.remove(server.getLevel(Benchmark.KEY), CELL, monitor));
            context.waitFor(client -> client.level != null && !SharedFurniture.at(client.level, CELL).isEmpty()
                    && SharedFurniture.at(client.level, CELL).stream().noneMatch(member -> member.id().equals(monitor)), 400);
            System.out.println("Meridian shared cell survived chunk reload and world reopen; client received independent removal.");
        }
    }

    static void observe(ClientGameTestContext context, String address) {
        ExpeditionClientTest.connect(context, address);
        try {
            awaitExpedition(context);
            System.out.println("Meridian multiplayer participant ready");
            context.waitFor(client -> client.level != null && client.level.dimension().equals(Benchmark.KEY)
                    && SharedFurniture.at(client.level, CELL).stream()
                    .anyMatch(member -> member.model().asset().id().equals(MONITOR)), 2400);
            UUID monitor = context.computeOnClient(client -> SharedFurniture.at(client.level, CELL).stream()
                    .filter(member -> member.model().asset().id().equals(MONITOR)).findFirst().orElseThrow().id());
            System.out.println("Meridian multiplayer monitor " + monitor);
            context.waitFor(client -> client.level != null && client.level.dimension().equals(Benchmark.KEY)
                    && SharedFurniture.at(client.level, CELL).stream().anyMatch(member ->
                            member.model().asset().id().equals("meridian_series_140_desk_optimized"))
                    && SharedFurniture.at(client.level, CELL).stream().noneMatch(member -> member.id().equals(monitor)), 2400);
            System.out.println("Meridian multiplayer removal synchronized");
        } finally {
            context.runOnClient(client -> {
                if (client.getConnection() != null) client.disconnect(new net.minecraft.client.gui.screens.TitleScreen());
            });
        }
    }

    private static void awaitExpedition(ClientGameTestContext context) {
        context.waitFor(client -> client.player != null && client.level != null
                && client.level.dimension().equals(ComplexDimension.KEY) && client.player.getX() >= 1024, 1200);
    }

    private static void camera(ClientGameTestContext context, Vec3 point, String name) {
        context.runOnClient(client -> {
            client.options.hideGui = true;
            client.options.bobView().set(false);
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES, point);
            var monitor = SharedFurniture.at(client.level, CELL).stream()
                    .filter(member -> member.model().asset().id().equals(MONITOR)).findFirst().orElseThrow();
            var state = monitor.model().state(monitor.turn(), 0, 0, 0);
            var model = client.getBlockRenderer().getBlockModel(state);
            var mesh = model.collectParts(RandomSource.create(1)).getFirst();
            if (mesh != model.collectParts(RandomSource.create(2)).getFirst() || mesh.getQuads(null).isEmpty()) {
                throw new AssertionError("Meridian render resources were not reused");
            }
        });
        context.waitTicks(12);
        context.takeScreenshot(name);
    }
}
