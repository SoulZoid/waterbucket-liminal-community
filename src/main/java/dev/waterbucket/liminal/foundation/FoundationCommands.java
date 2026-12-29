package dev.waterbucket.liminal.foundation;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.waterbucket.liminal.benchmark.Benchmark;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

public final class FoundationCommands {
    private FoundationCommands() {}

    public static void attach(LiteralArgumentBuilder<CommandSourceStack> admin) {
        var lab = Commands.literal("foundation").requires(source -> source.hasPermission(2) && FoundationLab.enabled())
                .executes(context -> {
                    FoundationLab.visit(context.getSource().getPlayerOrException());
                    return 1;
                });
        var asset = Commands.argument("asset", StringArgumentType.word()).suggests((context, builder) -> {
            FoundationCatalog.blocks().forEach(block -> builder.suggest(block.asset().id()));
            return builder.buildFuture();
        });
        asset.then(Commands.argument("position", BlockPosArgument.blockPos()).executes(context -> action(context, pos -> {
            var object = FoundationCatalog.get(StringArgumentType.getString(context, "asset"));
            if (object == null) throw new IllegalArgumentException("Unknown foundation asset");
            FurniturePlacement.place(context.getSource().getLevel(), pos, object, 0, 0, 0);
            return "Placed " + object.asset().id();
        })));
        lab.then(Commands.literal("place").then(asset));
        var fractions = Commands.argument("z_quarters", IntegerArgumentType.integer(0, 3))
                .executes(context -> action(context, pos -> {
                    FurniturePlacement.adjust(context.getSource().getLevel(), pos,
                            IntegerArgumentType.getInteger(context, "turn"),
                            IntegerArgumentType.getInteger(context, "x_quarters"),
                            IntegerArgumentType.getInteger(context, "z_quarters"));
                    return "Adjusted furniture";
                }));
        var rotation = Commands.argument("turn", IntegerArgumentType.integer(0, 3))
                .then(Commands.argument("x_quarters", IntegerArgumentType.integer(0, 3)).then(fractions));
        lab.then(Commands.literal("adjust").then(Commands.argument("position", BlockPosArgument.blockPos()).then(rotation)));
        lab.then(Commands.literal("remove").then(Commands.argument("position", BlockPosArgument.blockPos())
                .executes(context -> action(context, pos -> {
                    FurniturePlacement.remove(context.getSource().getLevel(), pos);
                    return "Removed furniture";
                }))));
        lab.then(Commands.literal("inspect").then(Commands.argument("position", BlockPosArgument.blockPos())
                .executes(context -> action(context, pos -> {
                    var level = context.getSource().getLevel();
                    var state = level.getBlockState(pos);
                    if (!(state.getBlock() instanceof FurnitureBlock object)) return "No furniture at this cell";
                    return object.asset().id() + " anchor " + FurnitureBlock.anchor(pos, state).toShortString()
                            + " | collision " + state.getCollisionShape(level, pos).toAabbs()
                            + " | occlusion " + object.opticalShape(state).toAabbs()
                            + " | anchors " + java.util.Arrays.stream(object.asset().anchors())
                                    .map(FoundationCatalog.Point::name).toList();
                }))));
        lab.then(Commands.literal("shared").then(Commands.literal("place")
                .then(Commands.argument("asset", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            FoundationCatalog.blocks().forEach(block -> builder.suggest(block.asset().id()));
                            return builder.buildFuture();
                        })
                        .then(Commands.argument("location", Vec3Argument.vec3(false))
                                .then(Commands.argument("turn", IntegerArgumentType.integer(0, 3))
                                        .executes(context -> {
                                            var position = Vec3Argument.getVec3(context, "location");
                                            return sharedAction(context, BlockPos.containing(position), pos -> {
                                                var block = FoundationCatalog.get(StringArgumentType.getString(context, "asset"));
                                                if (block == null) throw new IllegalArgumentException("Unknown foundation asset");
                                                var member = SharedFurniture.place(context.getSource().getLevel(), block,
                                                        position, IntegerArgumentType.getInteger(context, "turn"));
                                                return "Placed " + member.model().asset().id() + " " + member.id();
                                            });
                                        })))))
                .then(Commands.literal("inspect").then(Commands.argument("position", BlockPosArgument.blockPos())
                        .executes(context -> action(context, pos -> {
                            var members = SharedFurniture.at(context.getSource().getLevel(), pos);
                            if (members.isEmpty()) return "No shared furniture at this cell";
                            return members.stream().map(member -> member.model().asset().id() + " " + member.id()
                                    + " at " + member.position()).collect(java.util.stream.Collectors.joining("\n"));
                        }))))
                .then(Commands.literal("remove").then(Commands.argument("position", BlockPosArgument.blockPos())
                        .then(Commands.argument("id", UuidArgument.uuid()).executes(context -> action(context, pos -> {
                            SharedFurniture.remove(context.getSource().getLevel(), pos, UuidArgument.getUuid(context, "id"));
                            return "Removed furniture";
                        }))))));
        lab.then(Commands.literal("workstation").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            if (!MeridianWorkstation.installed()) {
                context.getSource().sendFailure(Component.literal("This build is missing the private workstation resources"));
                return 0;
            }
            FoundationLab.visit(player);
            var origin = MeridianWorkstation.ORIGIN;
            var level = context.getSource().getServer().getLevel(Benchmark.KEY);
            try {
                FoundationLab.requireEditor(level, BlockPos.containing(origin));
                if (SharedFurniture.at(level, BlockPos.containing(origin)).isEmpty()) MeridianWorkstation.place(level, origin);
                player.teleportTo(level, origin.x, origin.y, origin.z + 2.65, java.util.Set.of(), 180, 14, false);
                context.getSource().sendSuccess(() -> Component.literal("Meridian workstation"), false);
                return 1;
            } catch (IllegalArgumentException | IllegalStateException failure) {
                context.getSource().sendFailure(Component.literal(failure.getMessage()));
                return 0;
            }
        }));
        lab.then(Commands.literal("visibility").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            var level = player.serverLevel();
            if (!level.dimension().equals(Benchmark.KEY)) return 0;
            context.getSource().sendSuccess(() -> Component.literal("Connected sectors with open doors · "
                    + FoundationLab.sectors(level, player.getX(), player.getZ())), false);
            return 1;
        }));
        lab.then(Commands.literal("boundaries").executes(FoundationCommands::boundaries));
        lab.then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(0, FoundationStress.LIMIT))
                .executes(context -> {
                    var source = context.getSource();
                    try {
                        int count = IntegerArgumentType.getInteger(context, "count");
                        FoundationStress.populate(source.getPlayerOrException(), count);
                        source.sendSuccess(() -> Component.literal("Foundation stress fixtures · " + count), false);
                        return 1;
                    } catch (IllegalStateException failure) {
                        source.sendFailure(Component.literal(failure.getMessage()));
                        return 0;
                    }
                })));
        lab.then(Commands.literal("stats").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            var level = player.serverLevel();
            if (!level.dimension().equals(Benchmark.KEY)) return 0;
            double tickMs = level.getServer().getAverageTickTimeNanos() / 1_000_000.0;
            context.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                    "Server %.2f ms/tick · %d shared furniture asset(s)", tickMs, FoundationCatalog.blocks().size())), false);
            return 1;
        }));
        admin.then(lab);
    }

    private static int boundaries(CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        var level = player.serverLevel();
        if (!level.dimension().equals(Benchmark.KEY)) return 0;
        for (var room : FoundationLab.ROOMS) {
            for (int x = room.minX(); x <= room.maxX() + 1; x++) {
                for (int z : new int[]{room.minZ(), room.maxZ() + 1}) level.sendParticles(player,
                        ParticleTypes.END_ROD, true, false, x, FoundationLab.FLOOR + 1.18, z, 1, 0, 0, 0, 0);
            }
            for (int z = room.minZ() + 1; z <= room.maxZ(); z++) {
                for (int x : new int[]{room.minX(), room.maxX() + 1}) level.sendParticles(player,
                        ParticleTypes.END_ROD, true, false, x, FoundationLab.FLOOR + 1.18, z, 1, 0, 0, 0, 0);
            }
        }
        return 1;
    }

    @FunctionalInterface
    private interface Action { String apply(BlockPos position); }

    private static int action(CommandContext<CommandSourceStack> context, Action operation)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return sharedAction(context, BlockPosArgument.getLoadedBlockPos(context, "position"), operation);
    }

    private static int sharedAction(CommandContext<CommandSourceStack> context, BlockPos pos, Action operation) {
        var source = context.getSource();
        try {
            FoundationLab.requireEditor(source.getLevel(), pos);
            String message = operation.apply(pos);
            source.sendSuccess(() -> Component.literal(message), false);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException failure) {
            source.sendFailure(Component.literal(failure.getMessage()));
            return 0;
        }
    }
}
