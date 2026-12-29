package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.generation.FoundryGreybox;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.generation.OfficeObjective.Control;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Two real clients exercise shared lift routes initiated by in-world panel input. */
final class FoundryMultiplayerTour {
    private FoundryMultiplayerTour() {}

    static void run(ClientGameTestContext context) {
        String address = System.getProperty("waterbucket_liminal.smoke_address");
        boolean leader = "Leader".equals(System.getProperty("waterbucket_liminal.group_role"));
        String peer = leader ? "LiminalGuest" : "LiminalLeader";
        context.runOnClient(client -> {
            client.options.hideGui = true;
            client.options.renderDistance().set(4);
        });
        ExpeditionClientTest.connect(context, address);
        try {
            context.waitFor(client -> client.player != null && client.level != null && client.screen == null
                    && FieldEquipment.floorView().seed() == 719, 2400);
            Pocket root = pocket(context);
            var plan = FoundryGreybox.plan(719, 0);
            var lift = LiftLayout.at(plan, plan.entry());
            double front = root.z() + lift.z();
            double x = root.x() + lift.x();
            OfficeTour.walk(context, x - 1.5, front - (leader ? 2.3 : 3.3));
            var call = block(root, plan.objective().landingControl(plan, Control.CALL));
            if (leader) {
                clickCall(context, call);
                context.waitFor(client -> LiftFurniture.open(client.level, plan, root, plan.entry()), 900);
                OfficeTour.walk(context, x + .55, front - 1.65);
                OfficeTour.walk(context, x + .55, front + 2);
                LiftVisualTour.pressTravel(context, plan, root);
                context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival(), 1800);
                Pocket destination = pocket(context);
                var arrival = FoundryGreybox.plan(FieldEquipment.floorView().seed(), 1);
                context.waitFor(client -> LiftFurniture.open(client.level, arrival, destination, arrival.entry()), 600);
                context.takeScreenshot("leader-separated");
                context.waitTicks(100);
                if (!context.computeOnClient(client -> LiftFurniture.open(client.level, arrival, destination, arrival.entry()))) {
                    throw new AssertionError("Remote call moved an occupied cab");
                }
                var upper = block(destination, FoundryGreybox.returnPanel(arrival));
                LiftVisualTour.click(context, upper, new Vec3(upper.getX() + .94, upper.getY() + .35, upper.getZ() + .5));
                context.waitFor(client -> Atmosphere.status().depth() == 0
                        && LiftFurniture.open(client.level, plan, root, plan.entry()) && sees(client, peer), 1800);
                System.out.println("FOUNDRY_MULTIPLAYER_RETURN_AND_REUNION");
                context.takeScreenshot("leader-reunited");
                context.waitTicks(100);
            } else {
                context.waitFor(client -> !sees(client, peer) && Atmosphere.status().depth() == 0, 2400);
                System.out.println("FOUNDRY_MULTIPLAYER_SEPARATION");
                context.takeScreenshot("guest-remained-behind");
                clickCall(context, call);
                context.waitFor(client -> client.level.getBlockState(call)
                        .getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT), 200);
                System.out.println("FOUNDRY_MULTIPLAYER_CALL_QUEUED");
                context.waitFor(client -> sees(client, peer) && LiftFurniture.open(client.level, plan, root, plan.entry()), 1800);
                context.takeScreenshot("guest-reunited");
                context.waitTicks(60);
                context.runOnClient(client -> {
                    client.getConnection().getConnection().disconnect(Component.literal("Foundry capture reconnect"));
                    client.disconnect(new TitleScreen());
                });
                context.waitFor(client -> client.level == null && client.getConnection() == null, 200);
                ExpeditionClientTest.connect(context, address);
                context.waitFor(client -> client.player != null && FieldEquipment.floorView().seed() == 719
                        && Atmosphere.status().depth() == 0, 1000);
                System.out.println("FOUNDRY_MULTIPLAYER_RECONNECT");
            }
        } finally {
            context.runOnClient(client -> {
                if (client.getConnection() != null) client.disconnect(new TitleScreen());
            });
        }
    }

    private static boolean sees(net.minecraft.client.Minecraft client, String peer) {
        return client.level.players().stream().anyMatch(player -> player.getGameProfile().getName().equals(peer)
                && FieldEquipment.floorView().contains(player.getX(), player.getZ()));
    }

    private static Pocket pocket(ClientGameTestContext context) {
        var floor = context.computeOnClient(client -> FieldEquipment.floorView());
        return new Pocket(floor.originX() / Pocket.SPACING - 1, floor.originZ() / Pocket.SPACING - 1);
    }

    private static void clickCall(ClientGameTestContext context, BlockPos position) {
        LiftVisualTour.click(context, position, new Vec3(position.getX() + .5, position.getY() + .224, position.getZ() + .95));
    }

    private static BlockPos block(Pocket pocket, dev.waterbucket.liminal.generation.OfficeObjective.Point point) {
        return new BlockPos(pocket.x() + point.x(), Pocket.BASE_Y + point.y(), pocket.z() + point.z());
    }
}
