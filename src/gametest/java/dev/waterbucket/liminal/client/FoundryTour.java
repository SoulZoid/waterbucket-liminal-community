package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.generation.FoundryGreybox;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.generation.OfficeObjective.Control;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

final class FoundryTour {
    private record View(double x, double z, int yaw) {}

    private FoundryTour() {}

    static void capture(ClientGameTestContext context) {
        String id = System.getProperty("waterbucket_liminal.foundry_tour");
        long seed = Long.getLong("waterbucket_liminal.foundry_seed", 719);
        View[] views = switch (id) {
            case "env_002" -> new View[]{new View(32.5, 14.5, -90), new View(41.5, 14.5, -58),
                    new View(65.5, 29.5, -90), new View(53.5, 38.5, 0)};
            case "env_003" -> new View[]{new View(30.5, 14.5, -90), new View(42.5, 17.5, -75),
                    new View(68.5, 46.5, 0), new View(48.5, 50.5, -45)};
            default -> throw new IllegalArgumentException("Unknown Foundry tour " + id);
        };
        context.runOnClient(client -> {
            client.options.hideGui = true;
            client.options.renderDistance().set(4);
            client.options.simulationDistance().set(5);
        });
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && client.screen == null, 1200);
            session.getServer().runCommand("execute as @a run liminal end");
            context.waitTicks(180);
            session.getServer().runCommand("execute as @a run liminal dev foundry " + id + " " + seed);
            context.waitFor(client -> client.player != null && client.level.dimension().equals(ComplexDimension.KEY)
                    && client.player.getX() > Pocket.SPACING && client.screen == null, 1200);
            var pocket = new Pocket(0, 0);
            // Real movement checks the shared five-block threshold from the freight lobby.
            session.getServer().runCommand(String.format(Locale.ROOT, "execute in waterbucket_liminal:complex run tp @a %f %d %f -90 0",
                    pocket.x() + 21.5, Pocket.BASE_Y + 1, pocket.z() + 14.5));
            context.waitFor(client -> Math.abs(client.player.getX() - pocket.x() - 21.5) < .1
                    && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 1200);
            OfficeTour.walk(context, pocket.x() + 29.5, pocket.z() + 14.5);
            System.out.println("FOUNDRY_THRESHOLD_OK " + id);
            for (int i = 0; i < views.length; i++) {
                var view = views[i];
                session.getServer().runCommand(String.format(Locale.ROOT, "execute in waterbucket_liminal:complex run tp @a %f %d %f %d 5",
                        pocket.x() + view.x(), Pocket.BASE_Y + 1, pocket.z() + view.z(), view.yaw()));
                context.waitTicks(30);
                context.takeScreenshot(id + "-seed" + seed + "-" + (i + 1));
                if (i == 1) ExpeditionClientTest.measureFrameTime(context, "FOUNDRY_RENDER " + id);
            }
            if (id.equals("env_002")) {
                var plan = FoundryGreybox.plan(seed, 0);
                var lift = LiftLayout.at(plan, plan.entry());
                double front = pocket.z() + lift.z();
                double x = pocket.x() + lift.x();
                session.getServer().runCommand(String.format(Locale.ROOT, "execute in waterbucket_liminal:complex run tp @a %f %d %f 0 0",
                        x - 1.5, Pocket.BASE_Y + 1, front - 2.3));
                context.waitTicks(30);
                var call = plan.objective().landingControl(plan, Control.CALL);
                var block = new BlockPos(pocket.x() + call.x(), Pocket.BASE_Y + call.y(), pocket.z() + call.z());
                LiftVisualTour.click(context, block, new Vec3(block.getX() + .5, block.getY() + .224, block.getZ() + .95));
                context.waitFor(client -> LiftFurniture.open(client.level, plan, pocket, plan.entry()), 600);
                OfficeTour.walk(context, x + .55, front - 1.65);
                OfficeTour.walk(context, x + .55, front + 2);
                LiftVisualTour.pressTravel(context, plan, pocket);
                context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival(), 1600);
                context.takeScreenshot("env_002-to-env_003-freight");
                System.out.println("FOUNDRY_FORWARD_OK env_002 -> env_003");
            }
            session.getServer().runCommand("execute as @a run liminal end");
            context.waitFor(client -> client.player.getX() < 3, 400);
            context.waitTicks(160);
        }
    }
}
