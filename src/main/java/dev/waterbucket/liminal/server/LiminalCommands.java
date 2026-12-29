package dev.waterbucket.liminal.server;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.expedition.ExpeditionRoster;
import dev.waterbucket.liminal.expedition.Expeditions.Run;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

final class LiminalCommands {
    private LiminalCommands() {}

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
            var admin = Commands.literal("dev").requires(source -> source.hasPermission(2));
            admin.then(Commands.literal("acoustic").requires(source -> source.hasPermission(2)
                            && Boolean.getBoolean("waterbucket_liminal.acoustic_lab"))
                    .executes(context -> acoustic(context, false))
                    .then(Commands.literal("pulse").executes(context -> acoustic(context, true)))
                    .then(Commands.literal("demo").executes(context -> begin(context, 719, Set.of(), false)))
                    .then(Commands.literal("gate").executes(context -> acousticNotice(context,
                            LiminalServer.get().acousticGate(context.getSource().getPlayerOrException()))))
                    .then(Commands.literal("station").then(Commands.argument("room", IntegerArgumentType.integer(0, 11))
                            .executes(context -> acousticNotice(context, LiminalServer.get().acousticStation(
                                    context.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(context, "room")))))));
            if (dev.waterbucket.liminal.generation.FoundryGreybox.enabled()) {
                admin.then(Commands.literal("foundry")
                        .then(Commands.argument("environment", StringArgumentType.word())
                                .executes(ctx -> preview(ctx, ThreadLocalRandom.current().nextLong()))
                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                        .executes(ctx -> preview(ctx, LongArgumentType.getLong(ctx, "seed")))
                                        .then(Commands.argument("members", EntityArgument.players())
                                                .executes(ctx -> {
                                                    Set<UUID> members = new HashSet<>();
                                                    EntityArgument.getPlayers(ctx, "members")
                                                            .forEach(player -> members.add(player.getUUID()));
                                                    return preview(ctx, LongArgumentType.getLong(ctx, "seed"), members);
                                                })))));
            }
            admin.then(Commands.literal("office")
                    .then(Commands.argument("seed", LongArgumentType.longArg())
                            .executes(context -> begin(context, LongArgumentType.getLong(context, "seed"), Set.of(), true))));
            admin.then(Commands.literal("start")
                    .then(Commands.argument("seed", LongArgumentType.longArg())
                            .executes(context -> begin(context, LongArgumentType.getLong(context, "seed"), Set.of(), false))
                            .then(Commands.argument("members", EntityArgument.players())
                                    .executes(context -> {
                                        Set<UUID> members = new HashSet<>();
                                        EntityArgument.getPlayers(context, "members").forEach(player -> members.add(player.getUUID()));
                                        return begin(context, LongArgumentType.getLong(context, "seed"), members, false);
                                    }))));
            admin.then(Commands.literal("depth")
                    .then(Commands.argument("depth", IntegerArgumentType.integer(0))
                            .executes(context -> withRun(context, (runtime, run) -> runtime.rebuild(run,
                                    IntegerArgumentType.getInteger(context, "depth"), run.forcedCorruption(), run.forcedAnomaly())))));
            admin.then(Commands.literal("regenerate")
                    .executes(context -> withRun(context, (runtime, run) -> runtime.rebuild(run,
                            run.depth(), run.forcedCorruption(), run.forcedAnomaly()))));
            admin.then(Commands.literal("corruption")
                    .then(Commands.argument("intensity", DoubleArgumentType.doubleArg(0, 1))
                            .executes(context -> withRun(context, (runtime, run) -> runtime.rebuild(run,
                                    run.depth(), DoubleArgumentType.getDouble(context, "intensity"), run.forcedAnomaly()))))
                    .then(Commands.literal("reset")
                            .executes(context -> withRun(context, (runtime, run) -> runtime.rebuild(run,
                                    run.depth(), null, run.forcedAnomaly())))));
            admin.then(Commands.literal("anomaly")
                    .then(Commands.argument("type", StringArgumentType.word())
                            .suggests((context, suggestions) -> {
                                for (Anomaly type : Anomaly.values()) suggestions.suggest(type.name().toLowerCase(Locale.ROOT));
                                suggestions.suggest("reset");
                                return suggestions.buildFuture();
                            })
                            .executes(context -> withRun(context, (runtime, run) -> {
                                String type = StringArgumentType.getString(context, "type");
                                Anomaly anomaly = type.equals("reset") ? null : Anomaly.valueOf(type.toUpperCase(Locale.ROOT));
                                runtime.rebuild(run, run.depth(), run.forcedCorruption(), anomaly);
                            }))));
            admin.then(Commands.literal("retire")
                    .then(Commands.argument("slot", IntegerArgumentType.integer(0,
                            dev.waterbucket.liminal.dimension.Pocket.SLOTS - 1)).executes(context -> {
                        try {
                            LiminalServer.get().endSlot(IntegerArgumentType.getInteger(context, "slot"));
                            return Command.SINGLE_SUCCESS;
                        } catch (IllegalStateException failure) {
                            throw asCommandError(failure);
                        }
                    })));
            admin.then(Commands.literal("graph")
                    .executes(context -> withRun(context, (runtime, run) ->
                            context.getSource().sendSuccess(() -> Component.literal(runtime.graphReport(run)), false)))
                    .then(Commands.argument("slot", IntegerArgumentType.integer(0,
                            dev.waterbucket.liminal.dimension.Pocket.SLOTS - 1)).executes(context -> {
                        try {
                            return acousticNotice(context, LiminalServer.get().graphReport(
                                    IntegerArgumentType.getInteger(context, "slot")));
                        } catch (IllegalStateException failure) {
                            throw asCommandError(failure);
                        }
                    })));
            admin.then(Commands.literal("stats")
                    .executes(context -> withRun(context, (runtime, run) -> {
                        var floor = runtime.floor(run);
                        String geometry = floor == null ? "preparing" : String.format(Locale.ROOT,
                                "%s, %d rooms, %d passages, %d anomalous rooms, %d blocks",
                                floor.theme(), floor.rooms().size(), floor.passages().size(),
                                floor.rooms().stream().filter(room -> room.anomaly() != Anomaly.NONE).count(),
                                runtime.plannedBlocks(run, floor));
                        String report = "Expedition " + run.id() + " | seed " + run.seed() + " | depth " + run.depth()
                                + " | " + geometry + " | dead " + run.dead().size() + "/" + run.roster().members().size()
                                + " | " + (runtime.busy(run) ? "working" : "ready");
                        context.getSource().sendSuccess(() -> Component.literal(report), false);
                    })));
            admin.then(Commands.literal("benchmark")
                    .then(Commands.literal("leave").executes(context -> {
                        LiminalServer.get().returnPlayer(context.getSource().getPlayerOrException());
                        return Command.SINGLE_SUCCESS;
                    }))
                    .then(Commands.argument("area", IntegerArgumentType.integer(1, 4))
                            .executes(context -> {
                                Benchmark.visit(context.getSource().getPlayerOrException(),
                                        IntegerArgumentType.getInteger(context, "area"));
                                return Command.SINGLE_SUCCESS;
                            })));
            dev.waterbucket.liminal.foundation.FoundationCommands.attach(admin);
            dispatcher.register(Commands.literal("liminal")
                    .then(Commands.literal("begin")
                            .executes(context -> begin(context, ThreadLocalRandom.current().nextLong(), Set.of(),
                                    dev.waterbucket.liminal.foundation.OfficeFurniture.completeCatalog())))
                    .then(Commands.literal("invite")
                            .then(Commands.argument("guest", EntityArgument.player())
                                    .executes(context -> party(context, true))))
                    .then(Commands.literal("join")
                            .then(Commands.argument("leader", EntityArgument.player())
                                    .executes(context -> party(context, false))))
                    .then(Commands.literal("leave").executes(context -> {
                        ServerPlayer player = context.getSource().getPlayerOrException();
                        return withRun(context, (runtime, run) -> runtime.leave(player, run));
                    }))
                    .then(Commands.literal("end").executes(context -> {
                        ServerPlayer player = context.getSource().getPlayerOrException();
                        return withRun(context, (runtime, run) -> {
                            if (!run.roster().leader().equals(player.getUUID()) && !context.getSource().hasPermission(2)) {
                                throw new IllegalStateException("Only the expedition leader can end the run");
                            }
                            runtime.end(run);
                            context.getSource().sendSuccess(() -> Component.literal("The expedition is being cleared."), false);
                        });
                    }))
                    .then(admin));
        });
    }

    private static int preview(CommandContext<CommandSourceStack> context, long seed)
            throws CommandSyntaxException {
        return preview(context, seed, new HashSet<>());
    }

    private static int preview(CommandContext<CommandSourceStack> context, long seed, Set<UUID> members)
            throws CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        members.add(player.getUUID());
        var roster = new ExpeditionRoster(player.getUUID(), members);
        try {
            LiminalServer.get().begin(seed, roster, true, StringArgumentType.getString(context, "environment"));
            return Command.SINGLE_SUCCESS;
        } catch (IllegalStateException | IllegalArgumentException failure) {
            throw asCommandError(failure);
        }
    }

    private static int acoustic(CommandContext<CommandSourceStack> context, boolean trigger)
            throws CommandSyntaxException {
        var source = context.getSource();
        return acousticNotice(context, LiminalServer.get().acousticProbe(source.getPlayerOrException(),
                trigger ? source.getPosition().add(0, .5, 0) : null));
    }

    private static int acousticNotice(CommandContext<CommandSourceStack> context, String report) {
        context.getSource().sendSuccess(() -> Component.literal(report), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int party(CommandContext<CommandSourceStack> context, boolean invite)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        LiminalServer runtime = LiminalServer.get();
        try {
            if (invite) runtime.invite(player, EntityArgument.getPlayer(context, "guest"));
            else runtime.accept(player, EntityArgument.getPlayer(context, "leader"));
            return Command.SINGLE_SUCCESS;
        } catch (IllegalStateException | IllegalArgumentException failure) {
            throw asCommandError(failure);
        }
    }

    private static int begin(CommandContext<CommandSourceStack> context, long seed, Set<UUID> members, boolean office)
            throws CommandSyntaxException {
        ServerPlayer leader = context.getSource().getPlayerOrException();
        Set<UUID> roster = new HashSet<>(members);
        roster.add(leader.getUUID());
        try {
            LiminalServer.get().begin(seed, new ExpeditionRoster(leader.getUUID(), roster), office);
            return Command.SINGLE_SUCCESS;
        } catch (IllegalStateException | IllegalArgumentException failure) {
            throw asCommandError(failure);
        }
    }

    private static int withRun(CommandContext<CommandSourceStack> context, Action action)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        try {
            LiminalServer runtime = LiminalServer.get();
            Run run = runtime.run(player);
            if (run == null) throw new IllegalStateException("You do not have an expedition");
            action.accept(runtime, run);
            return Command.SINGLE_SUCCESS;
        } catch (IllegalStateException | IllegalArgumentException failure) {
            throw asCommandError(failure);
        }
    }

    private static CommandSyntaxException asCommandError(RuntimeException failure) {
        return new SimpleCommandExceptionType(Component.literal(failure.getMessage())).create();
    }

    @FunctionalInterface
    private interface Action {
        void accept(LiminalServer runtime, Run run);
    }
}
