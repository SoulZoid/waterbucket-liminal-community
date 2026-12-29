package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.audio.NoiseHistory;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.server.LiminalServer;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class AcousticTour {
    private AcousticTour() {}

    static void play(ClientGameTestContext context) {
        try (var session = context.worldBuilder().create()) {
            context.waitFor(client -> client.player != null && Atmosphere.status().depth() == 0
                    && FieldEquipment.floorView().contains(client.player.getX(), client.player.getZ()), 1_200);
            session.getClientWorld().waitForChunksRender(1_200);
            var expedition = context.computeOnClient(client -> FieldEquipment.floorView().expedition());
            var door = session.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var level = player.serverLevel();
                var position = player.blockPosition().south(2);
                var oak = Blocks.OAK_DOOR.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                        .setValue(BlockStateProperties.OPEN, true);
                for (int z = 0; z <= 3; z++) {
                    level.setBlockAndUpdate(position.south(z), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(position.south(z).above(), Blocks.AIR.defaultBlockState());
                }
                level.setBlock(position, oak, 2);
                level.setBlock(position.above(),
                        oak.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 2);
                return position;
            });
            pulse(session.getServer(), door.south(3));
            float open = gain(session.getServer(), expedition);
            context.waitTicks(25);
            aimAtDoor(context, door.above());
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> !client.level.getBlockState(door).getValue(BlockStateProperties.OPEN), 150);
            pulse(session.getServer(), door.south(3));
            float closed = gain(session.getServer(), expedition);
            if (!(closed > 0 && closed < open * .72f)) {
                throw new AssertionError("Loaded test door transmission, open " + open + ", closed " + closed);
            }
            context.waitTicks(25);
            aimAtDoor(context, door.above());
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> client.level.getBlockState(door).getValue(BlockStateProperties.OPEN), 150);
            pulse(session.getServer(), door.south(3));
            float reopened = gain(session.getServer(), expedition);
            if (Math.abs(reopened - open) > .05f) {
                throw new AssertionError("Door reopening did not restore open transmission");
            }
            System.out.printf(Locale.ROOT, "Generated room A/B/A door pulse gain %.3f / %.3f / %.3f%n",
                    open, closed, reopened);
            context.waitTicks(12);
            context.getInput().holdKeyFor(GLFW.GLFW_KEY_W, 18);
            context.waitTicks(5);
            boolean movement = session.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                return LiminalServer.noisesNear(player.serverLevel(), expedition, player.getEyePosition(), .001f)
                        .stream().anyMatch(noise -> noise.category() == NoiseHistory.Category.FOOTSTEP);
            });
            if (!movement) throw new AssertionError("No server footstep reached the listener");
        }
    }

    private static void aimAtDoor(ClientGameTestContext context, BlockPos upper) {
        context.runOnClient(client -> {
            var shape = client.level.getBlockState(upper).getShape(client.level, upper).bounds();
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atLowerCornerOf(upper).add(shape.getCenter()));
        });
        context.waitTicks(5);
    }

    private static void pulse(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, BlockPos pos) {
        server.runCommand(String.format(Locale.ROOT, "execute as @a positioned %.1f %d %.1f run liminal dev acoustic pulse",
                pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5));
    }

    private static float gain(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server,
                              java.util.UUID expedition) {
        return server.computeOnServer(instance -> {
            var player = instance.getPlayerList().getPlayers().getFirst();
            return LiminalServer.noisesNear(player.serverLevel(), expedition, player.getEyePosition(), .001f)
                    .stream().filter(event -> event.category() == NoiseHistory.Category.MACHINERY)
                    .findFirst().orElseThrow().perception().gain();
        });
    }
}
