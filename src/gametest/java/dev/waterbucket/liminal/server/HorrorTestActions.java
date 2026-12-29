package dev.waterbucket.liminal.server;

import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

public final class HorrorTestActions {
    private HorrorTestActions() {}

    public static void dimLighting(ServerPlayer player) {
        LiminalServer runtime = LiminalServer.get();
        runtime.startBallastFault(runtime.run(player), 75);
    }

    public static Stalker placeStalker(ServerPlayer player) {
        return placeStalker(player, 4);
    }

    public static Stalker placeStalker(ServerPlayer player, int distance) {
        var level = player.serverLevel();
        var stalker = Stalker.TYPE.create(level, EntitySpawnReason.EVENT);
        if (stalker == null) throw new AssertionError("Could not create the stalker");
        for (Vec3 offset : List.of(new Vec3(0, 0, distance), new Vec3(0, 0, -distance),
                new Vec3(distance, 0, 0), new Vec3(-distance, 0, 0))) {
            stalker.snapTo(player.position().add(offset));
            if (!level.noCollision(stalker) || !stalker.hasLineOfSight(player)) continue;
            player.lookAt(EntityAnchorArgument.Anchor.EYES, stalker.getEyePosition());
            if (level.addFreshEntity(stalker)) return stalker;
        }
        throw new AssertionError("No clear position for the stalker in the arrival room");
    }

    public static void occludeStalker(ServerPlayer player, Stalker stalker) {
        Vec3 displacement = stalker.position().subtract(player.position());
        var middle = net.minecraft.core.BlockPos.containing(player.position().add(displacement.scale(.5)));
        boolean alongZ = Math.abs(displacement.z) > Math.abs(displacement.x);
        for (int horizontal = -2; horizontal <= 2; horizontal++) {
            for (int y = 0; y < 3; y++) {
                var pos = middle.offset(alongZ ? horizontal : 0, y, alongZ ? 0 : horizontal);
                player.serverLevel().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
        }
    }

    public static void startPursuit(ServerPlayer player, Stalker stalker) {
        for (int second = 0; second < 6; second++) {
            stalker.watch(player.serverLevel(), List.of(player), List.of());
        }
        if (!stalker.pursuing()) throw new AssertionError("Stalker did not pursue a visible nearby player");
    }

    public static void attack(ServerPlayer player, Stalker stalker) {
        stalker.watch(player.serverLevel(), List.of(player), List.of());
    }
}
