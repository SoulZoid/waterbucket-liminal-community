package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.DirectorFixture;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.generation.OfficeObjective.Control;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

final class DirectorLiftTour {
    private DirectorLiftTour() {}

    static void run(ClientGameTestContext context, String address, boolean leader, String peer) {
        var view = context.computeOnClient(client -> FieldEquipment.floorView());
        var root = new Architect(Corruption.DEFAULT, AnomalyPolicy.DEFAULT)
                .commercialOffice(view.seed(), view.depth(), null, null, view.geometry());
        var pocket = new Pocket(view.originX() / Pocket.SPACING - 1, view.originZ() / Pocket.SPACING - 1);
        var lift = LiftLayout.at(root, root.exit());
        double front = pocket.z() + lift.z();
        double x = pocket.x() + lift.x();
        var stand = new Vec3(leader ? x - 1.5 : x + 1.45, Pocket.BASE_Y + 1, front - 2.3);
        // The dedicated-server operator can position the test clients without rewriting the input path.
        System.out.printf(Locale.ROOT, "DIRECTOR_STAND %.2f %.2f %.2f%n", stand.x, stand.y, stand.z);
        context.waitFor(client -> client.player.position().distanceToSqr(stand) < .08
                && client.levelRenderer.isSectionCompiled(client.player.blockPosition()), 2400);
        if (leader) {
            var call = root.objective().landingControl(root, Control.CALL);
            var block = new BlockPos(pocket.x() + call.x(), Pocket.BASE_Y + call.y(), pocket.z() + call.z());
            LiftVisualTour.click(context, block, new Vec3(block.getX() + .5, block.getY() + .224, block.getZ() + .95));
        }
        context.waitFor(client -> LiftFurniture.open(client.level, root, pocket, root.exit()), 600);
        if (leader) {
            OfficeTour.walk(context, x + .55, front - 1.65);
            OfficeTour.walk(context, x + .55, front + 2);
            context.waitFor(client -> client.level.players().stream().anyMatch(other ->
                    other.getGameProfile().getName().equals(peer) && other.getZ() > front + 2.8), 500);
            LiftVisualTour.pressTravel(context, root, pocket);
            context.waitFor(client -> Atmosphere.status().depth() == 1 && !Atmosphere.status().liftArrival(), 1600);
            var next = context.computeOnClient(client -> FieldEquipment.floorView());
            var fixture = DirectorFixture.plan(next.seed(), next.depth());
            var destination = new Pocket(pocket.slot(), next.originZ() / Pocket.SPACING - 1);
            context.waitFor(client -> LiftFurniture.open(client.level, fixture, destination, fixture.entry()), 300);
            System.out.println("DIRECTOR_FORWARD_OK");
            context.waitTicks(160);
            LiftVisualTour.pressTravel(context, fixture, destination);
            context.waitFor(client -> Atmosphere.status().depth() == 0 && !Atmosphere.status().liftArrival()
                    && LiftFurniture.open(client.level, root, pocket, root.exit()), 1000);
            System.out.println("DIRECTOR_RETURN_OK");
            context.waitTicks(80);
        } else {
            OfficeTour.walk(context, x + 1.45, front + 3);
            context.waitFor(client -> {
                double opening = LiftFurniture.opening(client.level, root, pocket, root.exit());
                return opening >= 0 && opening < .98;
            }, 1000);
            context.runOnClient(client -> {
                client.getConnection().getConnection().disconnect(Component.literal("Director test disconnect"));
                client.disconnect(new TitleScreen());
            });
            context.waitFor(client -> client.level == null && client.getConnection() == null, 120);
            context.waitTicks(100);
            ExpeditionClientTest.connect(context, address);
            context.waitFor(client -> client.player != null && Atmosphere.status().depth() == 0
                    && Math.abs(client.player.getX() - x) < 4
                    && client.player.getZ() < front, 500);
            System.out.println("DIRECTOR_DISCONNECT_RECOVERED_AT_SOURCE");
            context.waitFor(client -> client.level.players().stream().anyMatch(other ->
                    other.getGameProfile().getName().equals(peer) && other.getZ() >= front + 1.5
                            && other.getZ() < front + 4), 1200);
            System.out.println("DIRECTOR_REUNION_OK");
        }
    }
}
