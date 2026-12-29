package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.expedition.EnvironmentRegistry;
import dev.waterbucket.liminal.expedition.ExpeditionDirector;
import dev.waterbucket.liminal.expedition.ObjectiveRoutes;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Direction;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Exit;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Generation;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Result;
import dev.waterbucket.liminal.expedition.ExpeditionDirector.Rule;

import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.anomaly.Anomaly;
import dev.waterbucket.liminal.anomaly.AnomalyPolicy;
import dev.waterbucket.liminal.audio.LiminalSounds;
import dev.waterbucket.liminal.audio.ExpeditionAcoustics;
import dev.waterbucket.liminal.audio.AcousticGraph;
import dev.waterbucket.liminal.audio.Footfalls;
import dev.waterbucket.liminal.audio.NoiseHistory;
import dev.waterbucket.liminal.corruption.Corruption;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.expedition.ExpeditionRoster;
import dev.waterbucket.liminal.expedition.Expeditions;
import dev.waterbucket.liminal.expedition.Expeditions.Run;
import dev.waterbucket.liminal.generation.Facing;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.NativeRoom;
import dev.waterbucket.liminal.generation.OfficeObjective;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.DirectorFixture;
import dev.waterbucket.liminal.generation.FoundryGreybox;
import dev.waterbucket.liminal.generation.Surface;
import dev.waterbucket.liminal.network.ExpeditionStatus;
import dev.waterbucket.liminal.network.FieldAppearance;
import dev.waterbucket.liminal.network.SupplyAction;
import dev.waterbucket.liminal.interaction.FieldTarget;
import dev.waterbucket.liminal.interaction.PrimaryInput;
import dev.waterbucket.liminal.network.RoomView;
import dev.waterbucket.liminal.network.LiftReady;
import dev.waterbucket.liminal.network.KitMessage;
import dev.waterbucket.liminal.network.LiftRide;
import dev.waterbucket.liminal.foundation.LiftFurniture;
import dev.waterbucket.liminal.generation.LiftLayout;
import dev.waterbucket.liminal.server.ExpeditionStore.Footprint;
import dev.waterbucket.liminal.server.ExpeditionStore.Snapshot;
import dev.waterbucket.liminal.survival.Exposure;
import dev.waterbucket.liminal.survival.PhysicalKit;
import dev.waterbucket.liminal.survival.Flashlight;
import dev.waterbucket.liminal.survival.CameraMode;
import dev.waterbucket.liminal.survival.EquipmentSlot;
import dev.waterbucket.liminal.survival.SurvivalRules;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LiminalServer {
    private static final boolean REQUIRE_OFFICE_POWER_RESTORATION =
            Boolean.getBoolean("waterbucket_liminal.require_office_power_restoration");
    private static final Logger LOG = LoggerFactory.getLogger("waterbucket_liminal");
    private static final boolean DEBUG_HORROR = Boolean.getBoolean("waterbucket_liminal.debug_horror");
    private static final String OFFICE = "meridian_office";
    private static final String MAIN_POWER = "main_power";
    private static final String ONLINE = "online";
    private static final Rule FREIGHT = new Rule("freight_lift", Direction.FORWARD, 1, 6,
            Map.of(MAIN_POWER, ONLINE), Set.of(), false);
    private static final String ANNEX = "meridian_annex";
    private static final Rule ANNEX_TRIP = new Rule("freight_lift", Direction.FORWARD, 1, 6,
            Map.of(MAIN_POWER, ONLINE), Set.of(ANNEX), false);
    private static final Rule FREIGHT_RETURN = new Rule("freight_lift", Direction.RETURN, 1, 6,
            Map.of(MAIN_POWER, ONLINE), Set.of(), false);
    private static final boolean TRACE_DIRECTOR = Boolean.getBoolean("waterbucket_liminal.trace_director");
    private static final Set<Relative> LIFT_TRANSFER = Set.of(
            Relative.Y_ROT, Relative.X_ROT, Relative.DELTA_X, Relative.DELTA_Y, Relative.DELTA_Z);
    private static final BlockPos HOLDING = new BlockPos(0, Pocket.BASE_Y + 1, 0);
    private static LiminalServer current;

    private final MinecraftServer server;
    private final ServerLevel level;
    private final ExpeditionStore store;
    private final Corruption corruption;
    private final SurvivalRules survivalRules;
    private final AnomalyPolicy anomalies;
    private final PhysicalInventory physical;
    private final ExpeditionStore.Snapshot recovered;
    private final Expeditions expeditions = new Expeditions();
    private final FloorWorkshop workshop;
    private final Map<Pocket, Footprint> footprints = new HashMap<>();
    private final Map<UUID, FreightCab> cabs = new HashMap<>();
    private final Map<LiftKey, LiftMotion> liftMotions = new HashMap<>();
    private final Map<Pocket, FloorPlan> ready = new HashMap<>();
    private final Map<Pocket, List<Runnable>> retirementWaiters = new HashMap<>();
    private final ArrayDeque<RetirementRetry> retirementRetries = new ArrayDeque<>();
    private final Set<Pocket> persistedFloors = new HashSet<>();
    private final Set<Integer> busy = new HashSet<>();
    private final EnvironmentRegistry environmentRegistry = EnvironmentRegistry.builtIn();
    private final ObjectiveRoutes freightRoutes = ObjectiveRoutes.load("office_routes", environmentRegistry.get(OFFICE).objectives());
    private final Map<UUID, ExpeditionDirector> graphs = new HashMap<>();
    private final Map<UUID, Invitation> invitations = new HashMap<>();
    private final Map<UUID, Checkpoint> pendingResume = new HashMap<>();
    private final Map<Pocket, Long> ballastFaults = new HashMap<>();
    private final Map<Pocket, Stalker> residents = new HashMap<>();
    private record OfficeSound(BlockPos source, OfficeEvent type) {}
    private final Map<Pocket, EnvironmentalEvents<OfficeSound>> events = new HashMap<>();
    private final Map<Pocket, HorrorDirector> directors = new HashMap<>();
    private Map<UUID, Vec3> previousPositions = Map.of();
    private final Set<UUID> raisedCameras = new HashSet<>();
    private final Map<UUID, CameraMode> cameraModes = new HashMap<>();
    private final Set<UUID> flashlights = new HashSet<>();
    private final Map<UUID, Exposure> exposure = new HashMap<>();
    private final Map<UUID, FloorPlan> sentRooms = new HashMap<>();
    private final Map<UUID, Integer> visibleEquipment = new HashMap<>();
    private final Map<UUID, ExpeditionStatus> sentStatus = new HashMap<>();
    private final Map<Pocket, ExpeditionAcoustics> audio = new HashMap<>();
    private final Map<UUID, Footfalls> footfalls = new HashMap<>();
    private final net.minecraft.util.RandomSource audioRandom = net.minecraft.util.RandomSource.create();
    private boolean initialized;
    private int ticks;

    public static void register() {
        FloorWorkshop.registerTicketType();
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.TICKET_TYPE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "lift_motion"),
                LIFT_MOTION_TICKET);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            current = new LiminalServer(server);
            current.initialize();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (current != null && current.initialized) {
                current.physical.report();
                // Pending floor work remains journaled for the next server start.
                current.save();
            }
        });
        ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> {
            if (flush && current != null && current.initialized) current.markFloorsPersisted();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (current != null && current.initialized) current.markFloorsPersisted();
            current = null;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (current != null && current.initialized) current.tick();
            dev.waterbucket.liminal.foundation.OfficeDoor.push(server.getPlayerList().getPlayers());
        });
        // This event fires after vanilla has attached the player to its original chunk map.
        ServerPlayerEvents.JOIN.register(player -> {
            if (current != null && current.initialized) current.join(player);
        });
        ServerPlayNetworking.registerGlobalReceiver(SupplyAction.TYPE, (action, context) -> {
            if (current != null && current.initialized) current.supplyAction(context.player(), action);
        });
        ServerPlayNetworking.registerGlobalReceiver(LiftReady.TYPE, (ack, context) -> {
            if (current != null && current.initialized) current.liftReady(context.player(), ack);
        });
        ServerPlayNetworking.registerGlobalReceiver(dev.waterbucket.liminal.network.KitMessage.Move.TYPE, (move, context) -> {
            if (current != null && current.initialized) current.moveEquipment(context.player(), move);
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (current != null && current.level == world && entity instanceof net.minecraft.world.entity.item.ItemEntity
                    && entity.getTags().contains("liminal_equipment") && !current.physical.hasDrop(entity.getUUID())) {
                entity.discard();
            }
        });
        EntityTrackingEvents.START_TRACKING.register((entity, viewer) -> {
            if (current != null && entity instanceof ServerPlayer equipmentPlayer) {
                current.physical.send(viewer, equipmentPlayer);
                current.physical.sendHandling(viewer, equipmentPlayer);
                current.sendEquipmentAppearance(viewer, equipmentPlayer,
                        current.visibleEquipment.getOrDefault(equipmentPlayer.getUUID(), -1));
            }
        });
        EntityTrackingEvents.STOP_TRACKING.register((entity, viewer) -> {
            if (entity instanceof ServerPlayer && ServerPlayNetworking.canSend(viewer, FieldAppearance.TYPE)) {
                ServerPlayNetworking.send(viewer, new FieldAppearance(entity.getId(), -1));
                if (ServerPlayNetworking.canSend(viewer, dev.waterbucket.liminal.network.KitMessage.View.TYPE)) {
                    ServerPlayNetworking.send(viewer, new dev.waterbucket.liminal.network.KitMessage.View(
                            entity.getId(), 0, new int[6], null));
                }
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (current != null) {
                // A disconnected carrier may be in a moving cab. Keep the pack in the
                // UUID-keyed journal until they return, die or retire the expedition.
                current.physical.leave(handler.player, current.run(handler.player), false);
                current.clearInteraction(handler.player.getUUID());
                current.cabs.values().forEach(cab -> cab.removeRider(handler.player.getUUID()));
                current.footfalls.remove(handler.player.getUUID());
                current.invitations.remove(handler.player.getUUID());
                current.lowerCamera(handler.player.getUUID());
                current.flashlights.remove(handler.player.getUUID());
                current.visibleEquipment.remove(handler.player.getUUID());
                current.sentStatus.remove(handler.player.getUUID());
                current.sentRooms.remove(handler.player.getUUID());
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, original, taken, blocked) -> {
            if (current != null && entity instanceof ServerPlayer player && taken > 0 && !blocked) {
                current.handoffs.remove(player.getUUID());
                current.physical.hurt(player);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damage) -> {
            if (current != null && entity instanceof ServerPlayer player) current.died(player);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (current != null && current.initialized) current.returnPlayer(newPlayer);
        });
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> interactions(world));
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> interactions(world));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> interactions(world));
        UseItemCallback.EVENT.register((player, world, hand) -> interactions(world));
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> interactions(world));
        LiminalCommands.register();
    }

    static LiminalServer get() {
        if (current == null || !current.initialized) throw new IllegalStateException("The complex has not initialized");
        return current;
    }

    private static InteractionResult interactions(Level world) {
        return world.dimension().equals(ComplexDimension.KEY) ? InteractionResult.FAIL : InteractionResult.PASS;
    }

    private LiminalServer(MinecraftServer server) {
        this.server = server;
        level = Objects.requireNonNull(server.getLevel(ComplexDimension.KEY), "Liminal dimension was not loaded");
        store = new ExpeditionStore(server.getWorldPath(LevelResource.ROOT).resolve("waterbucket-liminal"));
        corruption = store.policy();
        survivalRules = store.survivalRules();
        anomalies = store.anomalies();
        physical = new PhysicalInventory(store, level);
        recovered = store.load();
        workshop = new FloorWorkshop(level);
    }

    private void initialize() {
        if (recovered.floors().stream().anyMatch(footprint -> footprint.geometryVersion()
                >= dev.waterbucket.liminal.generation.OfficeArchitecture.MERIDIAN_VERSION
                && !FoundryGreybox.supports(footprint.generator())
                && !DirectorFixture.GENERATOR.equals(footprint.generator()))) {
            dev.waterbucket.liminal.foundation.OfficeFurniture.requireCatalog();
        }
        prepareHolding();
        recovered.runs().forEach(run -> {
            expeditions.install(run);
            for (UUID player : run.roster().members()) {
                int seconds = recovered.exposureSeconds().getOrDefault(player, 0);
                if (seconds > 0 && !run.dead().contains(player)) exposure.put(player, new Exposure(Math.min(seconds, 45)));
            }
            var state = recovered.graphs().get(run.id());
            if (state != null) {
                var graph = new ExpeditionDirector(environmentRegistry, state);
                var root = graph.environment(run.pocket().page());
                if (root == null || !root.region().equals(run.pocket()) || root.seed() != run.seed()) {
                    throw new IllegalStateException("Expedition graph does not match its saved run " + run.id());
                }
                graphs.put(run.id(), graph);
            }
        });
        for (Footprint footprint : recovered.floors()) {
            if (footprints.putIfAbsent(footprint.pocket(), footprint) != null) {
                throw new IllegalStateException("Duplicate expedition footprint " + footprint.pocket());
            }
        }
        for (int slot = 0; slot < Pocket.SLOTS; slot++) {
            Run run = expeditions.slot(slot);
            int expeditionSlot = slot;
            List<Pocket> old = footprints.keySet().stream().filter(pocket -> pocket.slot() == expeditionSlot).toList();
            if (old.isEmpty() && run == null) continue;
            if (run != null && footprints.containsKey(run.pocket()) && footprints.get(run.pocket()).office()) {
                var graph = graphs.computeIfAbsent(run.id(), ignored -> officeGraph(run));
                for (var node : graph.snapshot().environments()) {
                    var saved = footprints.get(node.region());
                    graph.generation(node.region().page(), recovered.completed().contains(node.region()) && saved != null
                            ? Generation.READY : Generation.ALLOCATED);
                    if (saved != null && saved.mainPower()
                            && environmentRegistry.get(node.definition()).objectives().contains(MAIN_POWER)) {
                        graph.objective(node.region().page(), MAIN_POWER, ONLINE);
                    }
                }
            }
            if (run != null && recovered.completed().contains(run.pocket())) {
                boolean migrateStock = physical.needsStockMigration(run.id());
                for (Pocket pocket : old) {
                    if (!recovered.completed().contains(pocket)) continue;
                    var plan = FloorWorkshop.plan(footprints.get(pocket));
                    ready.put(pocket, plan);
                    persistedFloors.add(pocket);
                    if (migrateStock && footprints.get(pocket).office()
                            && !FoundryGreybox.supports(footprints.get(pocket).generator())
                            && !DirectorFixture.GENERATOR.equals(footprints.get(pocket).generator())) {
                        var shell = Blueprint.of(plan, footprints.get(pocket).geometryVersion() >= 6);
                        physical.stockTrays(run.id(), dev.waterbucket.liminal.foundation.OfficeFurniture.plan(plan, shell, pocket));
                    }
                    if (LiftLayout.installed(plan)) {
                        LiftFurniture.reset(level, plan, pocket, plan.entry());
                        LiftFurniture.reset(level, plan, pocket, plan.exit());
                        installLanding(pocket, plan);
                    }
                }
                if (migrateStock) physical.finishProvisioning(run.id());
                Pocket parked = recovered.landings().getOrDefault(run.id(), run.pocket());
                if (LiftLayout.installed(floor(run))) {
                    cabs.put(run.id(), new FreightCab(ready.containsKey(parked) ? parked : run.pocket()));
                }
                var unfinished = old.stream().filter(pocket -> !ready.containsKey(pocket)).toList();
                clean(unfinished, () -> {});
                continue;
            }
            busy.add(slot);
            if (run == null) expeditions.hold(slot);
            Footprint resume = run == null ? null : footprints.getOrDefault(run.pocket(), footprint(run));
            clean(old, () -> {
                if (run == null) completeRetirement(expeditionSlot);
                else paint(run, resume.currentGeometry(), null);
            });
        }
        save();
        initialized = true;
        LOG.info("Waterbucket Liminal complex initialized with {} saved expeditions", recovered.runs().size());
    }

    private void prepareHolding() {
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                for (int y = 0; y <= 4; y++) {
                    if (y == 0 || y == 4 || Math.abs(x) == 3 || Math.abs(z) == 3) {
                        Surface surface = y == 0 ? Surface.VINYL
                                : y == 4 ? Surface.CEILING_TILE : Surface.DAMP_WALL;
                        level.setBlockAndUpdate(new BlockPos(x, Pocket.BASE_Y + y, z), LiminalBlocks.state(surface));
                    }
                }
            }
        }
        level.setBlockAndUpdate(HOLDING.offset(0, 2, -1), LiminalBlocks.state(Surface.FLUORESCENT_FAULT));
        level.setBlockAndUpdate(HOLDING.offset(-2, 1, 0),
                LiminalBlocks.state(Surface.WALL_VENT, Facing.WEST));
    }

    Run begin(long seed, ExpeditionRoster roster) {
        return begin(seed, roster, dev.waterbucket.liminal.foundation.OfficeFurniture.completeCatalog());
    }

    Run begin(long seed, ExpeditionRoster roster, boolean office) {
        return begin(seed, roster, office, OFFICE);
    }

    Run begin(long seed, ExpeditionRoster roster, boolean office, String definition) {
        boolean greybox = FoundryGreybox.enabled() && FoundryGreybox.supports(definition);
        if (!greybox && !OFFICE.equals(definition)) throw new IllegalArgumentException("Unknown Foundry environment");
        if (office && !greybox) {
            dev.waterbucket.liminal.foundation.OfficeFurniture.requireCatalog();
            var footprint = environmentRegistry.get(OFFICE).footprint();
            if (footprint.width() < dev.waterbucket.liminal.generation.Architect.X_SIZE
                    || footprint.length() < dev.waterbucket.liminal.generation.Architect.Z_SIZE) {
                throw new IllegalStateException("Office generator exceeds its declared region footprint");
            }
        }
        Run run = expeditions.start(seed, roster);
        if (office) graphs.put(run.id(), rootGraph(run, definition));
        busy.add(run.pocket().slot());
        for (ServerPlayer player : online(run)) {
            player.setHealth(player.getMaxHealth());
            exposure.remove(player.getUUID());
            placeHolding(player);
        }
        var footprint = greybox ? new Footprint(run.pocket(), seed, 0, null, null, corruption, anomalies,
                dev.waterbucket.liminal.generation.OfficeArchitecture.VERSION, true, Set.of(), definition)
                : Footprint.of(run, corruption, anomalies, office);
        paint(run, footprint, null);
        return run;
    }

    void rebuild(Run location, int depth, Double forcedCorruption, Anomaly forcedAnomaly) {
        int slot = location.pocket().slot();
        Run run = expeditions.slot(slot);
        if (run == null || floor(run) == null || busy(run)) {
            throw new IllegalStateException("Wait for the current floor operation to finish");
        }
        if (ready.keySet().stream().filter(pocket -> pocket.slot() == slot).count() > 1) {
            throw new IllegalStateException("A shared expedition already has multiple persistent floors");
        }
        if (FoundryGreybox.supports(footprints.get(run.pocket()).generator())) {
            throw new IllegalStateException("Retire the Foundry expedition, then preview again with the desired seed");
        }
        if (floor(run).objective() != null) dev.waterbucket.liminal.foundation.OfficeFurniture.requireCatalog();
        busy.add(slot);
        Run destination = run.next(run.pocket().opposite(), depth, forcedCorruption, forcedAnomaly);
        online(run).forEach(player -> {
            treatments.remove(player.getUUID());
            lowerCamera(player.getUUID());
        });
        paint(destination, Footprint.of(destination, corruption, anomalies, floor(run).objective() != null), run.pocket());
    }

    private Footprint footprint(Run run) {
        return Footprint.of(run, corruption, anomalies);
    }

    private void paint(Run destination, Footprint footprint, Pocket previous) {
        prepareFloor(destination.id(), footprint, () -> {
            Run latest = expeditions.slot(destination.pocket().slot());
            Run updated = latest.next(destination.pocket(), destination.depth(),
                    destination.forcedCorruption(), destination.forcedAnomaly());
            expeditions.replace(updated);
            if (footprint.office() && (previous != null || !graphs.containsKey(updated.id()))) {
                // Developer geometry rebuilds replace the sandbox root, never add a forward environment.
                graphs.put(updated.id(), officeGraph(updated));
                recordGeneration(footprints.get(updated.pocket()), Generation.READY);
                if (LiftLayout.installed(floor(updated))) installLanding(updated.pocket(), floor(updated));
            }
            cabs.remove(updated.id());
            if (LiftLayout.installed(floor(updated))) cabs.put(updated.id(), new FreightCab(updated.pocket()));
            if (previous != null) {
                ready.remove(previous);
                audio.remove(previous);
                directors.remove(previous);
                ballastFaults.remove(previous);
            }
            save();
            online(updated).forEach(player -> {
                if (player.serverLevel().dimension().equals(Benchmark.KEY)) return;
                returnPlayer(player);
                if (!updated.dead().contains(player.getUUID())) {
                    player.playNotifySound(LiminalSounds.DEPARTURE, SoundSource.AMBIENT, .45f, 1);
                }
            });
            clean(previous == null ? List.of() : List.of(previous), () -> busy.remove(updated.pocket().slot()));
            LOG.info("Liminal expedition {} entered depth {}", updated.id(), updated.depth());
        }, () -> {
            if (previous == null) {
                busy.remove(destination.pocket().slot());
                end(expeditions.slot(destination.pocket().slot()));
            } else {
                clean(List.of(destination.pocket()), () -> busy.remove(destination.pocket().slot()));
            }
        });
    }

    private void prepareFloor(UUID expedition, Footprint saved, Runnable completed, Runnable failed) {
        Footprint footprint = !REQUIRE_OFFICE_POWER_RESTORATION && saved.office()
                && !saved.mainPower() ? saved.powered() : saved;
        Pocket pocket = footprint.pocket();
        if (footprints.putIfAbsent(pocket, footprint) != null) {
            throw new IllegalStateException("The destination still contains another floor");
        }
        recordGeneration(footprint, Generation.PREPARING);
        save();
        Runnable onFailure = () -> {
            recordGeneration(footprint, Generation.FAILED);
            save();
            failed.run();
        };
        try {
            workshop.write(footprint, false, () -> {
                var plan = FloorWorkshop.plan(footprint);
                try {
                    if (LiftLayout.installed(plan)) installLanding(pocket, plan);
                } catch (RuntimeException failure) {
                    LOG.error("Could not install expedition landing {}", pocket, failure);
                    onFailure.run();
                    return;
                }
                ready.put(pocket, plan);
                recordGeneration(footprint, Generation.READY);
                completed.run();
                save();
            }, failure -> onFailure.run(), cells -> physical.provision(expedition, cells));
        } catch (RuntimeException failure) {
            // Planning failed before the workshop queued any writes.
            LOG.error("Could not plan expedition environment {}", pocket, failure);
            footprints.remove(pocket);
            onFailure.run();
        }
    }

    private ExpeditionDirector officeGraph(Run run) {
        return rootGraph(run, OFFICE);
    }

    private ExpeditionDirector rootGraph(Run run, String definition) {
        var random = new java.util.SplittableRandom(run.seed());
        var characteristics = Map.of("desolate", random.nextDouble(), "investigative", random.nextDouble(),
                "anomalous", random.nextDouble());
        return new ExpeditionDirector(environmentRegistry, run.seed(), run.pocket(), run.depth(), definition,
                characteristics, null);
    }

    private void recordGeneration(Footprint footprint, Generation status) {
        Run run = expeditions.slot(footprint.pocket().slot());
        var graph = run == null ? null : graphs.get(run.id());
        int page = footprint.pocket().page();
        if (graph == null || graph.environment(page) == null) return;
        graph.generation(page, status);
        if (footprint.mainPower() && environmentRegistry.get(graph.environment(page).definition())
                .objectives().contains(MAIN_POWER)) graph.objective(page, MAIN_POWER, ONLINE);
    }

    int plannedBlocks(Run run, FloorPlan floor) {
        var generator = footprints.get(run.pocket()).generator();
        var blueprint = FoundryGreybox.supports(generator) ? FoundryGreybox.blueprint(generator, floor)
                : Blueprint.of(floor);
        return blueprint.occupied().size();
    }

    String graphReport(int slot) {
        Run run = expeditions.slot(slot);
        if (run == null) throw new IllegalStateException("No active expedition in this slot");
        return graphReport(run);
    }

    String graphReport(Run run) {
        var graph = graphs.get(run.id());
        if (graph == null) return "No director graph for this development environment";
        var cab = cabs.get(run.id());
        return new com.google.gson.Gson().toJson(Map.of(
                "expedition", run.id(),
                "graph", graph.snapshot(),
                "escapeReservationIntact", graph.escapeReservationIntact(),
                "cab", cab == null ? "none" : cab.phase.name(),
                "preparedRegions", ready.keySet().stream().filter(pocket -> pocket.slot() == run.pocket().slot()).count(),
                "loadedRegions", ready.keySet().stream().filter(pocket -> pocket.slot() == run.pocket().slot())
                        .filter(this::hasLoadedRegionChunk).count(),
                "dimensionLoadedChunks", level.getChunkSource().getLoadedChunksCount(),
                "workshopTickets", workshop.ticketCount(),
                "liftTickets", liftMotions.values().stream().flatMap(motion -> motion.chunks().stream()).distinct().count()));
    }

    private boolean hasLoadedRegionChunk(Pocket pocket) {
        int width = dev.waterbucket.liminal.generation.Architect.X_SIZE;
        int length = dev.waterbucket.liminal.generation.Architect.Z_SIZE;
        for (int x = 0; x < width; x += 16) {
            for (int z = 0; z < length; z += 16) {
                if (level.hasChunk((pocket.x() + x) >> 4, (pocket.z() + z) >> 4)) return true;
            }
        }
        return false;
    }

    private void installLanding(Pocket pocket, FloorPlan plan) {
        var office = new OfficeFloor(level, pocket, plan);
        office.installLiftControls();
        var group = expeditions.slot(pocket.slot());
        var graph = group == null ? null : graphs.get(group.id());
        if (graph != null && hasFeed(graph, pocket, plan)) {
            var feed = new FreightFeed(pocket, plan);
            var bay = physical.bay(group.id(), feed);
            feed.install(level, bay);
            feed.display(level, graph.environment(pocket.page()).objectives(), freightRoutes);
            physical.save();
            sampleFeed(group, pocket, feed, bay);
        }
        if (FoundryGreybox.supports(footprints.get(pocket).generator())) {
            var panel = FoundryGreybox.returnPanel(plan);
            level.setBlockAndUpdate(new BlockPos(pocket.x() + panel.x(), Pocket.BASE_Y + panel.y(),
                    pocket.z() + panel.z()), LiminalBlocks.state(Surface.LIFT_PANEL));
        }
        if (graph == null || !hasFeed(graph, pocket, plan)) office.callLit(false);
        var lamp = liftGate(pocket, plan, LiftLayout.landing(plan)).offset(0, 2, 2);
        var state = level.getBlockState(lamp);
        var lit = net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
        if (state.hasProperty(lit) && (graph == null || !hasFeed(graph, pocket, plan))) {
            level.setBlockAndUpdate(lamp, state.setValue(lit, true));
        }
    }

    void invite(ServerPlayer leader, ServerPlayer guest) {
        Run target = run(leader);
        if (leader == guest || target == null || !target.roster().leader().equals(leader.getUUID())
                || !atArrival(leader, target) || target.roster().members().size() >= 6
                || target.roster().members().contains(guest.getUUID())) {
            throw new IllegalStateException("Expedition leaders can invite up to five teammates from the arrival room");
        }
        Invitation previous = invitations.get(guest.getUUID());
        if (previous != null && previous.run().equals(target.id())) {
            throw new IllegalStateException("This player already has your invitation");
        }
        invitations.put(guest.getUUID(), new Invitation(target.id(), level.getGameTime() + 20 * 120));
    }

    void accept(ServerPlayer guest, ServerPlayer leader) {
        Run target = run(leader);
        Run former = run(guest);
        Invitation invitation = invitations.get(guest.getUUID());
        if (target == null || invitation == null || invitation.expires() <= level.getGameTime()
                || !invitation.run().equals(target.id()) || !target.roster().leader().equals(leader.getUUID())) {
            throw new IllegalStateException("No active expedition invitation from this player");
        }
        if (!atArrival(leader, target) || target.roster().members().size() >= 6) {
            throw new IllegalStateException("The leader must be in their arrival room with a free place");
        }
        var targetGraph = graphs.get(target.id());
        if (targetGraph != null && targetGraph.terminal(guest.getUUID())) {
            throw new IllegalStateException("This player has already finished this expedition");
        }
        if (former != null) {
            if (former.roster().members().size() != 1 || !atArrival(guest, former)) {
                throw new IllegalStateException("Join from your solo arrival room before descending");
            }
            end(former);
        } else if (guest.serverLevel() != level || guest.blockPosition().distManhattan(HOLDING) > 9) {
            throw new IllegalStateException("Join from the holding room");
        }
        invitations.remove(guest.getUUID());
        expeditions.enroll(expeditions.slot(target.pocket().slot()), guest.getUUID());
        save();
        returnPlayer(guest);
    }

    void leave(ServerPlayer player, Run location) {
        UUID id = player.getUUID();
        Run group = expeditions.slot(location.pocket().slot());
        if (group.roster().members().size() == 1) {
            end(group);
            return;
        }
        if (busy(group) || inTransit(location, id)
                || (!group.dead().contains(id) && !atArrival(player, location))) {
            throw new IllegalStateException("Leave from the arrival room outside a lift trip");
        }
        physical.leave(player, location, true);
        var graph = graphs.get(group.id());
        if (graph != null) graph.leave(id);
        expeditions.leave(group, id);
        clearInteraction(id);
        invitations.remove(id);
        if (group.roster().leader().equals(id))
            invitations.values().removeIf(invitation -> invitation.run().equals(group.id()));
        footfalls.remove(id);
        lowerCamera(id);
        flashlights.remove(id);
        exposure.remove(id);
        pendingResume.remove(id);
        save();
        placeHolding(player);
    }

    private boolean atArrival(ServerPlayer player, Run run) {
        FloorPlan plan = floor(run);
        if (run.depth() != 0 || run.dead().contains(player.getUUID()) || !player.isAlive()
                || player.serverLevel() != level || plan == null || busy(run)) return false;
        FloorPlan.Room entry = plan.rooms().get(plan.entry());
        double x = player.getX() - run.pocket().x();
        double z = player.getZ() - run.pocket().z();
        return x > entry.left() && x < entry.right() && z > entry.north() && z < entry.south();
    }

    private record Invitation(UUID run, long expires) {}

    void endSlot(int slot) {
        Run active = expeditions.slot(slot);
        if (active == null) throw new IllegalStateException("No active expedition in this slot");
        end(active);
    }

    void end(Run location) {
        int slot = location.pocket().slot();
        Run run = expeditions.slot(slot);
        if (busy(run)) throw new IllegalStateException("Wait for the current floor operation to finish");
        online(run).forEach(player -> physical.leave(player, run, false));
        physical.retire(run);
        expeditions.retire(run);
        audio.keySet().removeIf(pocket -> pocket.slot() == slot);
        directors.keySet().removeIf(pocket -> pocket.slot() == slot);
        ballastFaults.keySet().removeIf(pocket -> pocket.slot() == slot);
        busy.add(slot);
        ready.keySet().removeIf(pocket -> pocket.slot() == slot);
        graphs.remove(run.id());
        cabs.remove(run.id());
        online(run).forEach(this::placeHolding);
        run.roster().members().forEach(player -> {
            clearInteraction(player);
            footfalls.remove(player);
            lowerCamera(player);
            flashlights.remove(player);
            exposure.remove(player);
            pendingResume.remove(player);
        });
        save();
        clean(footprints.keySet().stream().filter(pocket -> pocket.slot() == slot).toList(), () -> completeRetirement(slot));
    }

    private void completeRetirement(int slot) {
        expeditions.released(slot);
        busy.remove(slot);
    }

    private void clean(List<Pocket> candidates, Runnable completed) {
        List<Pocket> existing = candidates.stream().filter(footprints::containsKey).toList();
        if (existing.isEmpty()) {
            completed.run();
            return;
        }
        Pocket first = existing.getFirst();
        Runnable rest = () -> clean(existing.subList(1, existing.size()), completed);
        var waiting = retirementWaiters.get(first);
        if (waiting != null) {
            waiting.add(rest);
            return;
        }
        retirementWaiters.put(first, new ArrayList<>(List.of(rest)));
        retire(first);
    }

    private void retire(Pocket pocket) {
        try {
            workshop.retire(footprints.get(pocket), () -> {
                // The workshop has acknowledged the affected chunk writes and the region flush.
                // Keep the footprint journaled until this point so a restart can repeat the clear.
                events.remove(pocket);
                footprints.remove(pocket);
                persistedFloors.remove(pocket);
                save();
                retirementWaiters.remove(pocket).forEach(Runnable::run);
            }, failure -> retryRetirement(pocket, failure));
        } catch (RuntimeException failure) {
            retryRetirement(pocket, failure);
        }
    }

    private void retryRetirement(Pocket pocket, RuntimeException failure) {
        LOG.warn("Will retry clearing expedition pocket {}", pocket, failure);
        retirementRetries.addLast(new RetirementRetry(pocket, level.getGameTime() + 100));
    }

    public static void doorImpact(ServerLevel level, BlockPos position) {
        machinery(level, position, SoundEvents.WOODEN_DOOR_OPEN, NoiseHistory.Category.DOOR, 1.1f, .78f);
    }

    public static void doorSettled(ServerLevel level, dev.waterbucket.liminal.foundation.FurnitureInstance door,
                                   boolean closed) {
        var runtime = current;
        if (runtime == null || runtime.level != level) return;
        var position = door.position();
        for (var entry : runtime.footprints.entrySet()) {
            if (!entry.getKey().contains(position.x, position.y, position.z)) continue;
            var footprint = entry.getValue();
            var updated = footprint.settledDoor(door.id(), closed);
            if (updated != footprint) {
                entry.setValue(updated);
                runtime.save();
            }
            if (closed) machinery(level, door.anchor(), SoundEvents.IRON_TRAPDOOR_CLOSE,
                    NoiseHistory.Category.DOOR, .28f, 1.35f);
            return;
        }
    }

    private void markFloorsPersisted() {
        // World saves commit the chunk data. Generating a floor must never flush the whole dimension.
        persistedFloors.addAll(ready.keySet());
        save();
    }

    private void save() {
        var landings = new HashMap<UUID, Pocket>();
        cabs.forEach((id, cab) -> landings.put(id, cab.transferredAt >= 0 && cab.destination != null
                ? cab.destination : cab.landing));
        Map<UUID, ExpeditionDirector.State> states = new HashMap<>();
        graphs.forEach((id, graph) -> states.put(id, graph.snapshot()));
        Map<UUID, Integer> exposureSeconds = new HashMap<>();
        exposure.forEach((id, value) -> {
            if (value.seconds() > 0) exposureSeconds.put(id, value.seconds());
        });
        store.save(new Snapshot(2, List.copyOf(expeditions.active()), List.copyOf(footprints.values()),
                Set.copyOf(persistedFloors), landings, states, exposureSeconds));
    }

    Run run(ServerPlayer player) {
        Run group = playerRun(player.getUUID());
        return group == null || player.serverLevel() != level ? group : floorLocation(group, player.position());
    }

    Run playerRun(UUID player) { return expeditions.player(player); }

    private Run floorLocation(Run group, Vec3 position) {
        Pocket pocket = Pocket.at(group.pocket().slot(), position.x, position.y, position.z);
        Footprint footprint = ready.containsKey(pocket) ? footprints.get(pocket) : null;
        return footprint == null || pocket.equals(group.pocket()) ? group : atRegion(group, footprint);
    }

    private Run atRegion(Run group, Footprint footprint) {
        return group.next(footprint.pocket(), footprint.depth(), footprint.forcedCorruption(), footprint.forcedAnomaly());
    }

    FloorPlan floor(Run run) { return ready.get(run.pocket()); }

    boolean busy(Run run) {
        FreightCab cab = cabs.get(run.id());
        return busy.contains(run.pocket().slot()) || cab != null && cab.phase != CabPhase.PARKED;
    }

    private List<ServerPlayer> online(Run run) {
        List<ServerPlayer> players = new ArrayList<>();
        for (UUID id : run.roster().members()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) players.add(player);
        }
        return players;
    }

    private void join(ServerPlayer player) {
        Run run = run(player);
        if (run != null) {
            if (player.serverLevel() == level && run.pocket().contains(player.getX(), player.getY(), player.getZ())) {
                pendingResume.put(player.getUUID(), new Checkpoint(run.pocket(), player.blockPosition()));
            }
            returnPlayer(player);
            return;
        }
        try {
            begin(java.util.concurrent.ThreadLocalRandom.current().nextLong(),
                    new ExpeditionRoster(player.getUUID(), Set.of(player.getUUID())));
        } catch (IllegalStateException failure) {
            placeHolding(player);
            player.sendSystemMessage(Component.literal(failure.getMessage()));
        }
    }

    void returnPlayer(ServerPlayer player) {
        Run run = run(player);
        if (run != null && (player.serverLevel() != level
                || !run.pocket().contains(player.getX(), player.getY(), player.getZ()))) {
            var graph = graphs.get(run.id());
            Integer page = graph == null ? null : graph.location(player.getUUID());
            if (page != null) {
                var remembered = new Pocket(run.pocket().slot(), page);
                if (ready.containsKey(remembered)) run = atRegion(run, footprints.get(remembered));
            }
        }
        FloorPlan floor = run == null ? null : floor(run);
        if (floor == null) {
            placeHolding(player);
            return;
        }
        var entry = floor.rooms().get(floor.entry());
        boolean dead = run.dead().contains(player.getUUID());
        player.setGameMode(dead ? GameType.SPECTATOR : GameType.ADVENTURE);
        sendStatus(player, run);
        BlockPos center = new BlockPos(run.pocket().x() + entry.x(), Pocket.BASE_Y + 1, run.pocket().z() + entry.z());
        BlockPos target = arrivalPosition(player, run, center);
        Checkpoint checkpoint = pendingResume.remove(player.getUUID());
        if (checkpoint != null && checkpoint.pocket().equals(run.pocket()) && safe(checkpoint.position())) {
            target = checkpoint.position();
            var cab = cabs.get(run.id());
            if (cab != null && boarded(player, run.pocket(), floor)
                    && (!cab.landing.equals(run.pocket()) || cab.phase != CabPhase.PARKED || !cab.open)) {
                var gate = liftGate(run.pocket(), floor, LiftLayout.landing(floor));
                target = gate.offset(1, 0, -2);
            }
        }
        teleport(player, target);
        recordPresence(run, player);
    }

    private void recordPresence(Run run, ServerPlayer player) {
        var graph = graphs.get(run.id());
        int page = run.pocket().page();
        if (graph != null && player.isAlive() && !player.isSpectator() && graph.environment(page) != null) {
            graph.enter(player.getUUID(), page);
        }
    }

    private BlockPos arrivalPosition(ServerPlayer player, Run run, BlockPos center) {
        if (run.roster().members().size() == 1) return center;
        List<ServerPlayer> present = online(run);
        if (run.roster().leader().equals(player.getUUID()) && availableArrival(center, player, present)) return center;
        for (int radius = 2; radius <= 4; radius++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                    BlockPos spot = center.offset(x, 0, z);
                    if (availableArrival(spot, player, present)) return spot;
                }
            }
        }
        return center;
    }

    private boolean availableArrival(BlockPos spot, ServerPlayer player, List<ServerPlayer> present) {
        return safe(spot) && present.stream().noneMatch(other -> other != player && other.serverLevel() == level
                && other.distanceToSqr(spot.getX() + .5, spot.getY(), spot.getZ() + .5) < 2.25);
    }

    private boolean safe(BlockPos position) {
        return !level.getBlockState(position.below()).isAir()
                && level.getBlockState(position).isAir()
                && level.getBlockState(position.above()).isAir();
    }

    private void placeHolding(ServerPlayer player) {
        player.setGameMode(GameType.ADVENTURE);
        player.getFoodData().setFoodLevel(20);
        teleport(player, HOLDING);
        sendStatus(player, null);
    }

    private void teleport(ServerPlayer player, BlockPos pos) {
        player.closeContainer();
        player.resetFallDistance();
        if (player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5, Set.of(), 0, 0, true)) {
            level.getChunkSource().move(player);
        }
    }

    private void died(ServerPlayer player) {
        if (player.serverLevel().dimension().equals(Benchmark.KEY)) return;
        Run run = run(player);
        if (run == null || run.dead().contains(player.getUUID())) return;
        clearInteraction(player.getUUID());
        footfalls.remove(player.getUUID());
        physical.leave(player, run, true);
        expeditions.replace(expeditions.slot(run.pocket().slot()).kill(player.getUUID()));
        var graph = graphs.get(run.id());
        if (graph != null) graph.finish(player.getUUID(), ExpeditionDirector.Outcome.LOST);
        var cab = cabs.get(run.id());
        if (cab != null) cab.removeRider(player.getUUID());
        lowerCamera(player.getUUID());
        flashlights.remove(player.getUUID());
        exposure.remove(player.getUUID());
        save();
    }

    private void tick() {
        var retry = retirementRetries.peekFirst();
        if (retry != null && retry.at() <= level.getGameTime()) {
            retirementRetries.removeFirst();
            retire(retry.pocket());
        }
        workshop.tick();
        tickLiftDoors();
        sampleFootfalls();
        tickTreatments();
        tickLiftTrips();
        if (ticks % 20 == 0) physical.maintain();
        for (var player : server.getPlayerList().getPlayers()) {
            if (!physical.active(player)) continue;
            var location = run(player);
            if (physical.tick(player, location, canHandle(player, location))) {
                if (physical.kit(player).find(0) < 0 || physical.kit(player).find(0) > 1) flashlights.remove(player.getUUID());
                if (physical.kit(player).type(0) != 1) lowerCamera(player.getUUID());
                sendStatus(player, location);
            }
        }
        if (++ticks % 5 != 0) return;
        boolean sample = ticks % 20 == 0;
        if (sample) {
            ballastFaults.values().removeIf(expiry -> expiry <= level.getGameTime());
            invitations.values().removeIf(invitation -> invitation.expires() <= level.getGameTime());
        }
        Map<Run, List<ServerPlayer>> groups = sample ? new HashMap<>() : Map.of();
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!player.isAlive() || player.serverLevel().dimension().equals(Benchmark.KEY)) continue;
            Run run = run(player);
            FloorPlan floor = run == null ? null : floor(run);
            if (floor == null) {
                if (player.serverLevel() != level || player.blockPosition().distManhattan(HOLDING) > 9) placeHolding(player);
                sendStatus(player, null);
                continue;
            }
            if (player.serverLevel() != level || !run.pocket().contains(player.getX(), player.getY(), player.getZ())) {
                returnPlayer(player);
                continue;
            }
            sendStatus(player, run);
            if (run.dead().contains(player.getUUID())) continue;
            if (player.gameMode.getGameModeForPlayer() != GameType.ADVENTURE) player.setGameMode(GameType.ADVENTURE);
            if (sample) {
                recordPresence(run, player);
                updateFlashlight(player);
                CameraMode mode = cameraModes.getOrDefault(player.getUUID(), CameraMode.STANDARD);
                if (EquipmentSlot.selected(player) == EquipmentSlot.CAMERA
                        && (mode == CameraMode.INFRARED || mode == CameraMode.THERMAL || (mode == CameraMode.LOW_LIGHT && ticks % 40 == 0))) {
                    CameraMode.drain(player);
                    if (CameraMode.seconds(player) == 0) lowerCamera(player.getUUID());
                }
                physical.syncSupplies(player);
                if (!inTransit(run, player.getUUID())) survival(player);
                if (player.isAlive() && !busy.contains(run.pocket().slot()) && !inTransit(run, player.getUUID())) groups.computeIfAbsent(run, ignored -> new ArrayList<>()).add(player);
            }
            if (player.isAlive() && !busy(run) && run.depth() < Integer.MAX_VALUE && floor.objective() == null && onDeparture(player, run, floor)) {
                rebuild(run, run.depth() + 1, run.forcedCorruption(), run.forcedAnomaly());
            }
        }
        if (sample) {
            if (ticks % 160 == 0) groups.forEach(this::fixtureAmbience);
            Map<UUID, Vec3> positions = new HashMap<>();
            groups.forEach((run, players) -> updateHorror(run, players, positions));
            residents.entrySet().removeIf(entry -> {
                if (groups.keySet().stream().anyMatch(run -> run.pocket().equals(entry.getKey()))) return false;
                entry.getValue().discard();
                return true;
            });
            previousPositions = positions;
        }
    }

    private boolean officeThreat(Run run, List<ServerPlayer> players, HorrorDirector director) {
        var pocket = run.pocket();
        var graph = graphs.get(run.id());
        var plan = floor(run);
        if (graph == null || !hasFeed(graph, pocket, plan)) return false;
        var lift = LiftLayout.at(plan, LiftLayout.landing(plan));
        var exposed = players.stream().filter(p -> !p.isSpectator()
                && !lift.contains(p.getX() - pocket.x(), p.getY() - Pocket.BASE_Y, p.getZ() - pocket.z())).toList();
        var resident = residents.get(pocket);
        if (resident != null) {
            boolean pursuing = resident.pursuing();
            if (resident.isRemoved() || !resident.watch(level, exposed,
                    exposed.isEmpty() ? List.of() : acoustics(run).hearRecent(level, resident.position(), .09f))) {
                resident.discard();
                residents.remove(pocket);
                return false;
            }
            if (TRACE_DIRECTOR && pursuing != resident.pursuing()) {
                LOG.info("Resident pocket={} pursuing={} tick={}", pocket, resident.pursuing(), level.getGameTime());
            }
            return resident.pursuing();
        }
        if (exposed.isEmpty() || !director.threatOpportunity(Integer.getInteger("waterbucket_liminal.threat_interval", 65))) {
            return false;
        }
        var candidate = Stalker.TYPE.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        if (candidate == null) return false;
        double sillX = pocket.x() + lift.x(), sillZ = pocket.z() + lift.z();
        candidate.guardThreshold(new net.minecraft.world.phys.AABB(sillX - 1, Pocket.BASE_Y,
                sillZ + .82, sillX + 3, Pocket.BASE_Y + 4, sillZ + 4));
        var ports = plan.architecture().ports();
        int offset = level.random.nextInt(ports.size());
        boolean seekCover = Stalker.SEEK_COVER;
        Vec3 best = null;
        int bestScore = Integer.MAX_VALUE;
        // Try the inside of restricted rooms as well as the original hall positions.
        // Keep the random starting point as a tie breaker, especially during a blackout.
        for (int i = 0; i < ports.size() * (seekCover ? 2 : 1); i++) {
            var door = ports.get((i + offset) % ports.size());
            boolean inside = i >= ports.size();
            if (inside && !Stalker.serviceSpace(plan.rooms().get(door.room()))) continue;
            if (door.room() == plan.entry() || door.room() == plan.exit()) continue;
            int side = door.outward() == dev.waterbucket.liminal.generation.Facing.NORTH ? -1 : 1;
            var pos = new BlockPos(pocket.x() + door.x(), Pocket.BASE_Y + 1, pocket.z() + door.z() + side * (inside ? -4 : 2));
            if (!level.hasChunkAt(pos) || level.isEmptyBlock(pos.below())) continue;
            int light = level.getBrightness(LightLayer.BLOCK, pos.above());
            int score = light - (inside ? 3 : 0);
            if (score >= bestScore || (seekCover && light > 10)) continue;
            candidate.snapTo(Vec3.atBottomCenterOf(pos));
            if (exposed.stream().noneMatch(p -> p.distanceToSqr(candidate) < 34 * 34)
                    || players.stream().anyMatch(p -> p.distanceToSqr(candidate) < 14 * 14 || p.hasLineOfSight(candidate))
                    || !level.noCollision(candidate)) continue;
            best = candidate.position();
            bestScore = score;
            if (!seekCover || score == -3) break;
        }
        if (best != null) {
            candidate.preferShelter(plan, pocket);
            candidate.snapTo(best);
            if (level.addFreshEntity(candidate)) {
                residents.put(pocket, candidate);
                director.threatStarted();
                if (TRACE_DIRECTOR) LOG.info("Resident spawned pocket={} tick={}", pocket, level.getGameTime());
            }
        }
        return false;
    }

    private void updateHorror(Run run, List<ServerPlayer> players, Map<UUID, Vec3> positions) {
        // Groups are sampled once per occupied pocket. Sharing one clock would
        // shorten cooldowns and propagate pursuit across separated parties.
        HorrorDirector director = directors.computeIfAbsent(run.pocket(), pocket ->
                new HorrorDirector(run.seed() ^ run.id().getLeastSignificantBits()
                        ^ (0x9E3779B97F4A7C15L * pocket.page())));
        double darkness = 0;
        double noise = 0;
        double separation = 0;
        boolean inDanger = officeThreat(run, players, director);
        for (ServerPlayer player : players) {
            Vec3 position = player.position();
            UUID id = player.getUUID();
            positions.put(id, position);
            Exposure currentExposure = exposure.getOrDefault(id, Exposure.CLEAR);
            darkness = Math.max(darkness, currentExposure.seconds() / 45.0);
            inDanger |= survivalRules.lethalDarkness() && currentExposure.damaging();
            Vec3 previous = previousPositions.get(id);
            if (previous != null && previous.distanceToSqr(position) < 144) {
                noise = Math.max(noise, Math.min(1, previous.distanceTo(position) / 5) *
                        (player.isCrouching() ? .25 : 1));
            }
            if (players.size() > 1) {
                double nearest = Double.POSITIVE_INFINITY;
                for (ServerPlayer other : players) {
                    if (other != player) nearest = Math.min(nearest, player.distanceToSqr(other));
                }
                separation = Math.max(separation, Math.clamp((Math.sqrt(nearest) - 5) / 25, 0, 1));
            }
        }
        HorrorDirector.Tension before = director.tension();
        boolean cue = director.update(new HorrorDirector.Conditions(darkness, separation, noise,
                Math.clamp(run.depth() / 12.0, 0, 1), inDanger));
        if (DEBUG_HORROR && (before != director.tension() || cue)) {
            LOG.info("Expedition {} tension {} cue {}", run.id(), director.tension(), cue);
        }
        if (!cue && !inDanger) officeSounds(run, players);
        if (cue) {
            var architecture = floor(run).architecture();
            if ((architecture == null || !architecture.meridian()) && level.getRandom().nextInt(6) == 0) {
                startBallastFault(run, 32 + level.getRandom().nextInt(29));
            } else {
                playHorrorCue(run, players);
            }
        }
    }

    void startBallastFault(Run run, int duration) {
        ballastFaults.put(run.pocket(), level.getGameTime() + duration);
    }

    private void playHorrorCue(Run run, List<ServerPlayer> players) {
        FloorPlan plan = floor(run);
        ServerPlayer listener = players.get(level.getRandom().nextInt(players.size()));
        FloorPlan.Room source = null;
        double closest = Double.POSITIVE_INFINITY;
        for (FloorPlan.Room room : plan.rooms()) {
            double x = run.pocket().x() + room.x() + .5;
            double z = run.pocket().z() + room.z() + .5;
            double distance = listener.distanceToSqr(x, listener.getY(), z);
            if (distance < 81 || distance >= 576 || distance >= closest) continue;
            boolean occupied = players.stream().anyMatch(player -> player.distanceToSqr(x, player.getY(), z) < 36);
            if (!occupied) {
                source = room;
                closest = distance;
            }
        }
        if (source == null) return;
        boolean alternate = level.getRandom().nextBoolean();
        var sound = switch (NativeRoom.from(plan, source).family()) {
            case OFFICE -> alternate ? LiminalSounds.RELAY_CLICK : LiminalSounds.AIR_HANDLER;
            case TUNNEL -> alternate ? LiminalSounds.DUCT_KNOCK : SoundEvents.IRON_DOOR_CLOSE;
            case POOL -> alternate ? SoundEvents.POINTED_DRIPSTONE_DRIP_WATER : SoundEvents.GENERIC_SWIM;
            case STAIR -> alternate ? SoundEvents.STONE_STEP : LiminalSounds.DUCT_KNOCK;
        };
        Vec3 origin = new Vec3(run.pocket().x() + source.x() + .5, Pocket.BASE_Y + 2,
                run.pocket().z() + source.z() + .5);
        float pitch = .78f + level.getRandom().nextFloat() * .24f;
        emit(run, null, origin, NoiseHistory.Category.MACHINERY, sound, SoundSource.AMBIENT, 1.3f, pitch);
    }

    private void officeSounds(Run run, List<ServerPlayer> players) {
        var graph = graphs.get(run.id());
        var pocket = run.pocket();
        var plan = floor(run);
        if (graph == null || !hasFeed(graph, pocket, plan) || !footprints.get(pocket).mainPower()) return;
        var clock = events.computeIfAbsent(pocket, key -> new EnvironmentalEvents<>(plan.seed() ^ run.id().getMostSignificantBits()));
        var event = clock.sample(() -> {
            var feed = new FreightFeed(pocket, plan);
            var choices = new ArrayList<OfficeSound>();
            var signals = graph.environment(pocket.page()).objectives();
            boolean closed = physical.bay(run.id(), feed).closed;
            for (var type : OfficeEvent.values()) {
                if (!type.eligible(signals, closed)) continue;
                var room = plan.rooms().stream().filter(r -> r.template() == type.room).findFirst().orElse(null);
                if (room == null) continue;
                int height = switch (type) {
                    case FOOTFALLS, VENT, FAN -> room.height();
                    default -> 2;
                };
                var pos = type == OfficeEvent.RELAY ? feed.at(FreightFeed.COIL)
                        : new BlockPos(pocket.x() + room.x(), Pocket.BASE_Y + height, pocket.z() + room.z());
                if (type == OfficeEvent.RING) {
                    var phone = dev.waterbucket.liminal.generation.OfficeFixtures.extension(room);
                    pos = new BlockPos(pocket.x() + phone.x(), Pocket.BASE_Y + phone.y(), pocket.z() + phone.z());
                    if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(dev.waterbucket.liminal.dimension.PlantBlocks
                            .state(phone.model(), net.minecraft.core.Direction.NORTH).getBlock())) continue;
                }
                if (type == OfficeEvent.FEED || type == OfficeEvent.HISS || type == OfficeEvent.COMPRESSOR) {
                    String id = type == OfficeEvent.FEED ? "manifest" : type == OfficeEvent.HISS ? "isolate" : "prime";
                    pos = feed.stationPosition(level, id, type == OfficeEvent.COMPRESSOR);
                    if (pos == null) continue;
                }
                if (level.hasChunkAt(pos) && (height == 2 || !level.isEmptyBlock(pos))) {
                    choices.add(new OfficeSound(pos, type));
                }
            }
            choices.removeIf(choice -> players.stream().noneMatch(player -> {
                double distance = player.distanceToSqr(Vec3.atCenterOf(choice.source()));
                return distance >= 16 && distance <= 324;
            }));
            return choices;
        });
        if (event != null) emit(run, null, Vec3.atCenterOf(event.source()), NoiseHistory.Category.MACHINERY,
                LiminalSounds.office(event.type().sound), SoundSource.AMBIENT,
                event.type().volume, .94f + audioRandom.nextFloat() * .09f);
    }

    private void fixtureAmbience(Run run, List<ServerPlayer> players) {
        var plan = floor(run);
        if (players.isEmpty() || audioRandom.nextFloat() > .58f) return;
        var player = players.get(audioRandom.nextInt(players.size()));
        int x = player.getBlockX() - run.pocket().x();
        int z = player.getBlockZ() - run.pocket().z();
        for (var room : plan.rooms()) {
            if (x < room.left() || x >= room.right() || z < room.north() || z >= room.south()) continue;
            var geometry = NativeRoom.from(plan, room);
            if (geometry.family() == NativeRoom.Family.POOL) {
                var water = new BlockPos(run.pocket().x() + geometry.x() + 1, Pocket.BASE_Y + 1,
                        run.pocket().z() + geometry.z() + 1);
                if (level.hasChunkAt(water) && !level.getFluidState(water).isEmpty()) {
                    emit(run, null, Vec3.atCenterOf(water).add(0, .2, 0), NoiseHistory.Category.WATER,
                            SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.AMBIENT, .45f, .92f);
                }
                return;
            }
            var center = new BlockPos(run.pocket().x() + room.x(), Pocket.BASE_Y + room.height() - 1,
                    run.pocket().z() + room.z());
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-3, -1, -3), center.offset(3, 1, 3))) {
                if (!level.hasChunkAt(pos)) continue;
                var state = level.getBlockState(pos);
                if (!state.is(LiminalBlocks.state(Surface.OFFICE_FIXTURE).getBlock())
                        && !state.is(LiminalBlocks.state(Surface.OFFICE_LIGHT_SOURCE).getBlock())
                        && !state.is(LiminalBlocks.state(Surface.FLUORESCENT_COLD).getBlock())
                        && !state.is(LiminalBlocks.state(Surface.INDUSTRIAL_FIXTURE).getBlock())) continue;
                if (state.is(LiminalBlocks.state(Surface.OFFICE_LIGHT_SOURCE).getBlock()) && state.getLightEmission() == 0) continue;
                if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
                        && !state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) continue;
                emit(run, null, Vec3.atCenterOf(pos).add(0, -.55, 0), NoiseHistory.Category.MACHINERY,
                        LiminalSounds.AIR_HANDLER, SoundSource.AMBIENT, .23f, .94f);
                return;
            }
            return;
        }
    }

    /** Server-thread hook for authenticated sources such as an optional proximity voice adapter. */
    public static java.util.Optional<AcousticGraph.Perception> soundBetween(ServerPlayer source, ServerPlayer listener,
                                                                             float intensity) {
        LiminalServer runtime = current;
        if (runtime == null || !runtime.initialized || !Float.isFinite(intensity)) return java.util.Optional.empty();
        Run run = runtime.run(source);
        if (!runtime.canInteract(source, run) || !run.equals(runtime.run(listener))
                || !runtime.canInteract(listener, run)) return java.util.Optional.empty();
        return java.util.Optional.of(runtime.acoustics(run).perceive(runtime.level,
                listener.getEyePosition(), source.getEyePosition(), Math.clamp(intensity, 0, 2)));
    }

    /** Query server-generated gameplay noise without replaying sound or revealing an exact source. */
    public static List<ExpeditionAcoustics.HeardNoise> noisesNear(ServerLevel level, UUID expedition,
                                                                  Vec3 listener, float threshold) {
        LiminalServer runtime = current;
        if (runtime == null || runtime.level != level) return List.of();
        Run group = runtime.expeditions.active().stream().filter(run -> run.id().equals(expedition)).findFirst().orElse(null);
        if (group == null) return List.of();
        var engine = runtime.audio.get(runtime.floorLocation(group, listener).pocket());
        return engine == null ? List.of() : engine.hearRecent(level, listener, threshold);
    }

    private ExpeditionAcoustics acoustics(Run run) {
        FloorPlan floor = floor(run);
        return audio.computeIfAbsent(run.pocket(), pocket -> new ExpeditionAcoustics(run.id(), pocket, floor));
    }

    private void emit(Run run, ServerPlayer actor, Vec3 origin, NoiseHistory.Category kind,
                      net.minecraft.sounds.SoundEvent event, SoundSource source, float gain, float pitch) {
        if (floor(run) == null) return;
        acoustics(run).emit(level, online(run), actor, origin, kind, event, source, gain, pitch);
    }

    private void sampleFootfalls() {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Run run = run(player);
            if (!canInteract(player, run)) {
                footfalls.remove(player.getUUID());
                continue;
            }
            var step = footfalls.computeIfAbsent(player.getUUID(), id -> new Footfalls()).sample(player);
            if (step != null) emit(run, player, player.position().add(0, .13, 0),
                    step.category(), step.sound(), SoundSource.PLAYERS, step.intensity(), step.pitch());
        }
    }

    public static boolean machinery(ServerLevel level, BlockPos pos, net.minecraft.sounds.SoundEvent sound,
                          NoiseHistory.Category kind, float gain, float pitch) {
        var runtime = current;
        if (runtime == null || runtime.level != level || !runtime.initialized) return false;
        for (Run run : runtime.expeditions.active()) {
            Run location = runtime.floorLocation(run, Vec3.atCenterOf(pos));
            if (location.pocket().contains(pos.getX(), pos.getY(), pos.getZ())) {
                runtime.emit(location, null, Vec3.atCenterOf(pos), kind, sound, SoundSource.BLOCKS, gain, pitch);
                return true;
            }
        }
        return false;
    }

    String acousticProbe(ServerPlayer player, Vec3 pulse) {
        Run run = run(player);
        if (!canInteract(player, run)) return "Enter a ready expedition.";
        if (pulse != null) emit(run, null, pulse, NoiseHistory.Category.MACHINERY,
                LiminalSounds.DUCT_KNOCK, SoundSource.BLOCKS, 1.4f, 1);
        var engine = acoustics(run);
        var heard = engine.hearRecent(level, player.getEyePosition(), .012f);
        if (heard.isEmpty()) return engine.diagnostics(level, player.position());
        var signal = heard.getFirst().perception();
        return engine.diagnostics(level, player.position()) + String.format(java.util.Locale.ROOT,
                " · latest %s %.3f gain · %.2f high-frequency transmission · %.1fm · arrival %s",
                heard.getFirst().category(), signal.gain(), signal.brightness(), signal.length(),
                BlockPos.containing(signal.arrival()).toShortString());
    }

    String acousticStation(ServerPlayer player, int station) {
        Run run = run(player);
        if (!canInteract(player, run)) return "Enter a ready expedition.";
        var plan = floor(run);
        if (station >= plan.rooms().size()) return "There is no room with that index.";
        var room = plan.rooms().get(station);
        var center = new BlockPos(run.pocket().x() + room.x(), Pocket.BASE_Y + 1, run.pocket().z() + room.z());
        if (!safe(center)) return "The center of that room has no clear standing surface.";
        teleport(player, center);
        return "Station " + station + " · " + acousticProbe(player, null);
    }

    String acousticGate(ServerPlayer player) {
        Run run = run(player);
        if (!canInteract(player, run)) return "Enter a ready expedition.";
        BlockPos position = acoustics(run).portals().stream().filter(pos -> level.hasChunkAt(pos)
                        && player.distanceToSqr(Vec3.atCenterOf(pos)) < 144
                        && safe(pos) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(),
                        net.minecraft.core.Direction.UP))
                .min(java.util.Comparator.comparingDouble(pos -> player.distanceToSqr(Vec3.atCenterOf(pos))))
                .orElse(null);
        if (position == null) return "Move within twelve blocks of an open portal first.";
        var state = net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                        player.getDirection());
        level.setBlock(position, state, 2);
        level.setBlock(position.above(), state.setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
        return "Placed a wooden test door at " + position.toShortString() + ". Aim at it and right-click.";
    }



    private static final int LIFT_DWELL_TICKS = 65;
    private static final int EMPTY_TRAVEL_TICKS = 64;

    private enum CabPhase { PARKED, OPENING, CLOSING, MOVING }

    private static final class FreightCab {
        final Set<Pocket> calls = new java.util.LinkedHashSet<>();
        final Set<UUID> riders = new HashSet<>();
        final Set<UUID> waiting = new HashSet<>();
        Pocket landing;
        Pocket destination;
        Exit exit;
        PendingDeparture pending;
        CabPhase phase = CabPhase.PARKED;
        boolean open;
        long dwellUntil;
        long departedAt;
        long transferredAt = -1;
        long brakeAt = -1;
        boolean descending;

        FreightCab(Pocket landing) { this.landing = landing; }

        void removeRider(UUID rider) {
            riders.remove(rider);
            waiting.remove(rider);
        }
    }

    private static BlockPos liftGate(Pocket pocket, FloorPlan plan, int room) {
        var gate = OfficeObjective.doors(plan, room).getFirst();
        return new BlockPos(pocket.x() + gate.x(), Pocket.BASE_Y + 1, pocket.z() + gate.z());
    }

    private BlockPos landingGate(Pocket pocket) {
        FloorPlan plan = ready.get(pocket);
        return liftGate(pocket, plan, LiftLayout.landing(plan));
    }

    private void sendLiftRide(ServerPlayer player, LiftRide.Phase phase, Pocket pocket, FreightCab cab) {
        if (ServerPlayNetworking.canSend(player, LiftRide.TYPE)) {
            ServerPlayNetworking.send(player, new LiftRide(phase, landingGate(pocket), cab.departedAt,
                    cab.brakeAt, cab.descending));
        }
    }

    private boolean inTransit(Run run, UUID player) {
        var cab = cabs.get(run.id());
        return cab != null && cab.riders.contains(player);
    }

    private boolean inArrival(Run run, UUID player) {
        var cab = cabs.get(run.id());
        return cab != null && cab.transferredAt >= 0 && cab.riders.contains(player);
    }

    private record PendingDeparture(Exit exit, Pocket destination, UUID requester) {}

    private void tickLiftTrips() {
        long now = level.getGameTime();
        for (var group : expeditions.active()) {
            var cab = cabs.get(group.id());
            if (cab == null) continue;
            if (cab.phase == CabPhase.PARKED && cab.pending != null) {
                var request = cab.pending;
                var graph = graphs.get(group.id());
                var riders = boardedRiders(group, cab.landing, ready.get(cab.landing));
                var destination = graph.environment(request.destination().page());
                var result = graph.canTraverse(request.exit(), riders);
                if (!riders.contains(request.requester()) || !cab.open || destination.generation() == Generation.FAILED
                        || result != Result.NOT_READY && result != Result.RESOLVED) {
                    cab.pending = null;
                } else if (result == Result.RESOLVED && ready.containsKey(request.destination())) {
                    cab.pending = null;
                    closeCab(group, cab, request.destination(), request.exit());
                    continue;
                }
            }
            if (cab.phase == CabPhase.PARKED && now >= cab.dwellUntil && !cab.calls.isEmpty()) {
                Pocket call = cab.calls.iterator().next();
                if (call.equals(cab.landing)) {
                    if (cab.open) satisfyCall(cab, call);
                    else openCab(cab);
                } else if (boardedRiders(group, cab.landing, ready.get(cab.landing)).isEmpty()) {
                    closeCab(group, cab, call, null);
                }
            }
            if (cab.phase != CabPhase.MOVING || !ready.containsKey(cab.destination)) continue;
            if (cab.transferredAt < 0) {
                if (now - cab.departedAt < (cab.riders.isEmpty() ? EMPTY_TRAVEL_TICKS : 30)) continue;
                transferCab(cab, now);
                if (cab.phase != CabPhase.MOVING) continue;
            }
            if (cab.brakeAt < 0) {
                cab.waiting.removeIf(id -> {
                    var player = server.getPlayerList().getPlayer(id);
                    return player == null || player.hasDisconnected() || !player.isAlive()
                            || now - cab.transferredAt >= 200
                            || (!ServerPlayNetworking.canSend(player, LiftRide.TYPE) && now - cab.transferredAt >= 40);
                });
                if (!cab.waiting.isEmpty()) continue;
                if (cab.riders.isEmpty()) {
                    cab.brakeAt = now;
                    liftSound(group, cab.destination, cab, LiminalSounds.FREIGHT_STOP);
                } else if (now - cab.departedAt >= 115 && now - cab.transferredAt >= 20) {
                    long elapsed = now + 8 - cab.departedAt;
                    cab.brakeAt = cab.departedAt + (elapsed / LiftRide.LAMP_INTERVAL + 1) * LiftRide.LAMP_INTERVAL;
                    for (UUID id : cab.riders) {
                        var player = server.getPlayerList().getPlayer(id);
                        if (player != null) sendLiftRide(player, LiftRide.Phase.BRAKE, cab.destination, cab);
                    }
                }
                continue;
            }
            if (now - cab.brakeAt < LiftRide.BRAKE_TICKS + LiftRide.SETTLE_TICKS) continue;
            cab.landing = cab.destination;
            cab.destination = null;
            save();
            openCab(cab);
        }
    }

    private void openCab(FreightCab cab) {
        var pocket = cab.landing;
        var plan = ready.get(pocket);
        cab.phase = CabPhase.OPENING;
        moveLift(pocket, plan, LiftLayout.landing(plan), true, () -> {
            cab.open = true;
            cab.phase = CabPhase.PARKED;
            cab.dwellUntil = level.getGameTime() + LIFT_DWELL_TICKS;
            cab.riders.clear();
            cab.waiting.clear();
            cab.transferredAt = -1;
            satisfyCall(cab, pocket);
        });
    }

    private void satisfyCall(FreightCab cab, Pocket pocket) {
        if (cab.calls.remove(pocket)) new OfficeFloor(level, pocket, ready.get(pocket)).callLit(false);
    }

    private void closeCab(Run group, FreightCab cab, Pocket destination, Exit exit) {
        var source = cab.landing;
        var plan = ready.get(source);
        cab.phase = CabPhase.CLOSING;
        Runnable latched = () -> {
            cab.open = false;
            cab.riders.addAll(boardedRiders(group, source, plan));
            var graph = graphs.get(group.id());
            if (exit == null ? !cab.riders.isEmpty() : graph == null || graph.canTraverse(exit, cab.riders) != Result.RESOLVED) {
                openCab(cab);
                return;
            }
            if (exit != null && hasFeed(graph, source, plan)) {
                var feed = new FreightFeed(source, plan);
                var bay = physical.bay(group.id(), feed);
                var supply = sampleFeed(group, source, feed, bay).supply();
                if (supply == DispatchPower.LOCKED) {
                    openCab(cab);
                    return;
                }
                if (supply == DispatchPower.RESERVE) {
                    bay.battery.dischargeCell();
                    physical.save();
                    feed.controls(level, bay);
                    // The last pulse starts this ride, but cannot authorize another dispatch.
                    if (bay.charge() == 0) sampleFeed(group, source, feed, bay);
                }
            }
            cab.riders.forEach(this::clearInteraction);
            cab.phase = CabPhase.MOVING;
            cab.destination = destination;
            cab.exit = exit;
            cab.departedAt = level.getGameTime();
            cab.brakeAt = -1;
            cab.transferredAt = -1;
            Footprint existing = footprints.get(destination);
            cab.descending = existing == null || existing.depth() > plan.depth();
            for (UUID id : cab.riders) {
                sendLiftRide(server.getPlayerList().getPlayer(id), LiftRide.Phase.DEPART, source, cab);
            }
            liftSound(group, source, cab, LiminalSounds.FREIGHT_START);

        };
        if (cab.open) {
            moveLift(source, plan, LiftLayout.landing(plan), false, latched, () -> {
                cab.phase = CabPhase.PARKED;
                cab.dwellUntil = level.getGameTime() + LIFT_DWELL_TICKS;
            });
        } else {
            latched.run();
        }
    }

    private void transferCab(FreightCab cab, long now) {
        var from = landingGate(cab.landing);
        var to = landingGate(cab.destination);
        cab.riders.removeIf(id -> {
            var player = server.getPlayerList().getPlayer(id);
            return player == null || player.hasDisconnected() || !player.isAlive()
                    || !boarded(player, cab.landing, ready.get(cab.landing));
        });
        var group = expeditions.slot(cab.landing.slot());
        var graph = graphs.get(group.id());
        if (!cab.riders.isEmpty() && (graph == null || graph.canTraverse(cab.exit, cab.riders) != Result.RESOLVED)) {
            cab.destination = null;
            openCab(cab);
            return;
        }
        cab.transferredAt = now;
        var moved = new HashSet<UUID>();
        for (UUID id : cab.riders) {
            var player = server.getPlayerList().getPlayer(id);
            Vec3 offset = player.position().subtract(from.getX(), from.getY(), from.getZ());
            player.resetFallDistance();
            if (!player.teleportTo(level, to.getX() + offset.x, to.getY() + offset.y, to.getZ() + offset.z,
                    LIFT_TRANSFER, 0, 0, true)) continue;
            graph.enter(id, cab.destination.page());
            moved.add(id);
            level.getChunkSource().move(player);
            sendStatus(player, run(player));
            sendLiftRide(player, LiftRide.Phase.TRANSFER, cab.destination, cab);
        }
        cab.riders.retainAll(moved);
        cab.waiting.addAll(moved);
        if (!moved.isEmpty() && cab.exit != null && !cab.exit.name().equals("freight_return")) {
            var generator = footprints.get(cab.destination).generator();
            if (DirectorFixture.GENERATOR.equals(generator) || FoundryGreybox.supports(generator)
                    || ANNEX.equals(graph.environment(cab.destination.page()).definition())) {
                graph.connect(new Exit(cab.destination.page(), "freight_return"), cab.landing.page(),
                        FREIGHT_RETURN, moved);
            }
        }
        save();
    }

    private void liftSound(Run group, Pocket pocket, FreightCab cab, net.minecraft.sounds.SoundEvent sound) {
        var origin = Vec3.atCenterOf(landingGate(pocket));
        Run location = floorLocation(group, origin);
        var listeners = online(group).stream().filter(player -> !cab.riders.contains(player.getUUID())).toList();
        acoustics(location).emit(level, listeners, null, origin, NoiseHistory.Category.MACHINERY,
                sound, SoundSource.BLOCKS, .8f, 1);
    }

    private void liftReady(ServerPlayer player, LiftReady ack) {
        Run run = run(player);
        if (run == null || !run.id().equals(ack.expedition()) || run.depth() != ack.depth() || player.serverLevel() != level) return;
        var cab = cabs.get(run.id());
        if (cab != null && cab.phase == CabPhase.MOVING && cab.transferredAt >= 0
                && cab.departedAt == ack.departedAt() && cab.waiting.contains(player.getUUID())
                && run.pocket().equals(cab.destination) && boarded(player, run.pocket(), floor(run))) {
            cab.waiting.remove(player.getUUID());
        }
    }

    private boolean boarded(ServerPlayer player, Pocket pocket, FloorPlan plan) {
        return player.serverLevel() == level && LiftLayout.at(plan, LiftLayout.landing(plan)).contains(
                player.getX() - pocket.x(), player.getY() - Pocket.BASE_Y, player.getZ() - pocket.z());
    }

    private static boolean hasFeed(ExpeditionDirector graph, Pocket pocket, FloorPlan plan) {
        var node = graph.environment(pocket.page());
        return node != null && OFFICE.equals(node.definition()) && LiftLayout.installed(plan)
                && plan.depth() == 0 && !FoundryGreybox.enabled()
                && !Boolean.getBoolean("waterbucket_liminal.director_fixture");
    }

    private record FeedSample(boolean powered, DispatchPower supply) {}

    private FeedSample sampleFeed(
            Run group, Pocket pocket, FreightFeed feed, FreightFeed.Bay bay) {
        var reading = feed.read(level, footprints.get(pocket).mainPower(), bay);
        var graph = graphs.get(group.id());
        boolean mains = footprints.get(pocket).mainPower();
        freightRoutes.sample(graph, pocket.page(), FreightFeed.BUS, reading.busVolts() >= 20);
        freightRoutes.sample(graph, pocket.page(), FreightFeed.ID, reading.powered());
        feed.indicate(level, reading.powered());
        var supply = DispatchPower.select(mains, reading, freightRoutes, graph.environment(pocket.page()).objectives());
        feed.diagnose(level, bay, mains, supply);
        new OfficeFloor(level, pocket, floorForFeed(pocket)).callLit(supply != DispatchPower.LOCKED);
        return new FeedSample(reading.powered(), supply);
    }

    private FloorPlan floorForFeed(Pocket pocket) {
        var plan = ready.get(pocket);
        return plan == null ? FloorWorkshop.plan(footprints.get(pocket)) : plan;
    }

    private boolean operateFeed(ServerPlayer player, Run run, FloorPlan plan, BlockPos pos) {
        var pocket = run.pocket();
        var feed = new FreightFeed(pocket, plan);
        var bay = physical.bay(run.id(), feed);
        var cab = cabs.get(run.id());
        var graph = graphs.get(run.id());
        var station = feed.station(pos);
        if (station != null) {
            boolean changed = freightRoutes.latch(graph, pocket.page(), station);
            if (changed) {
                save();
                feed.display(level, graph.environment(pocket.page()).objectives(), freightRoutes);
                sampleFeed(run, pocket, feed, bay);
            }
            machinery(level, pos, changed ? LiminalSounds.RELAY_CLICK : LiminalSounds.DUCT_KNOCK,
                    NoiseHistory.Category.MACHINERY, .65f, changed ? 1.15f : .65f);
            return true;
        }
        if (!pos.equals(feed.at(FreightFeed.BREAKER)) && !pos.equals(feed.at(FreightFeed.SOCKET))
                && !pos.equals(feed.at(FreightFeed.COIL))) {
            if (sampleFeed(run, pocket, feed, bay).supply() != DispatchPower.LOCKED) return false;
            if (physical.allowUse(player)) {
                machinery(level, pos, LiminalSounds.DUCT_KNOCK, NoiseHistory.Category.MACHINERY, .48f, .68f);
            }
            return true;
        }
        if (cab == null || cab.phase != CabPhase.PARKED) return true;
        var before = feed.read(level, footprints.get(pocket).mainPower(), bay);
        if (pos.equals(feed.at(FreightFeed.COIL))) {
            if (!feed.seatCoil(level, bay, before)) return true;
            physical.save();
        } else if (pos.equals(feed.at(FreightFeed.BREAKER))) {
            bay.closed = !bay.closed;
            physical.save();
        } else {
            if (!bay.exchange(physical.kit(player))) return true;
            physical.changed(player);
            sendStatus(player, run);
        }
        feed.controls(level, bay);
        var after = sampleFeed(run, pocket, feed, bay);
        if (after.supply() == DispatchPower.LOCKED) {
            cab.calls.remove(pocket);
            if (cab.landing.equals(pocket)) cab.pending = null;
        }
        save();
        machinery(level, pos, LiminalSounds.RELAY_CLICK, NoiseHistory.Category.MACHINERY, .82f, bay.closed ? 1.15f : .8f);
        if (before.powered() != after.powered()) {
            machinery(level, feed.at(FreightFeed.COIL), after.powered() ? LiminalSounds.AIR_HANDLER : LiminalSounds.DUCT_KNOCK,
                    NoiseHistory.Category.MACHINERY, 1.15f, after.powered() ? 1f : .71f);
        }
        return true;
    }

    private void useOfficeControl(ServerPlayer player, BlockPos pos) {
        Run run = run(player);
        if (!canInteract(player, run) || !player.canInteractWithBlock(pos, 0)) return;
        FloorPlan plan = floor(run);
        if (plan.objective() == null) return;
        var office = new OfficeFloor(level, run.pocket(), plan);
        Footprint footprint = footprints.get(run.pocket());
        boolean returnRequested = false;
        if (FoundryGreybox.supports(footprint.generator())) {
            var panel = FoundryGreybox.returnPanel(plan);
            returnRequested = pos.equals(new BlockPos(run.pocket().x() + panel.x(), Pocket.BASE_Y + panel.y(),
                    run.pocket().z() + panel.z()));
        }
        var control = returnRequested ? OfficeObjective.Control.TRAVEL : office.controlAt(pos);
        var graph = graphs.get(run.id());
        boolean wired = graph != null && hasFeed(graph, run.pocket(), plan);
        if (wired && control != OfficeObjective.Control.BREAKER && operateFeed(player, run, plan, pos)) return;
        if (control == null) return;
        if (!footprint.mainPower()) {
            if (control != OfficeObjective.Control.BREAKER) return;
            footprints.put(run.pocket(), footprint.powered());
            recordGeneration(footprint.powered(), Generation.READY);
            office.restorePower();
            if (wired) {
                var feed = new FreightFeed(run.pocket(), plan);
                sampleFeed(run, run.pocket(), feed, physical.bay(run.id(), feed));
            }
            save();
            return;
        }
        if (control == OfficeObjective.Control.BREAKER) return;
        FreightCab cab = cabs.get(run.id());
        if (cab == null) {
            useLegacyLift(player, run, plan, office, control);
            return;
        }
        if (control == OfficeObjective.Control.CALL) {
            if (cab.phase == CabPhase.PARKED && run.pocket().equals(cab.landing)) {
                if (!cab.open) openCab(cab);
            } else if (cab.calls.add(run.pocket())) {
                office.callLit(true);
                machinery(level, pos, LiminalSounds.RELAY_CLICK, NoiseHistory.Category.MACHINERY, .55f, 1.1f);
            }
            return;
        }
        if (cab.phase != CabPhase.PARKED || !cab.open || !run.pocket().equals(cab.landing)
                || !boarded(player, run.pocket(), plan) || run.depth() == Integer.MAX_VALUE) return;
        if (graph == null || graph.environment(run.pocket().page()) == null) return;
        var riders = boardedRiders(run, run.pocket(), plan);
        riders.forEach(id -> recordPresence(run, server.getPlayerList().getPlayer(id)));
        boolean returning = returnRequested || DirectorFixture.GENERATOR.equals(footprint.generator())
                || ANNEX.equals(graph.environment(run.pocket().page()).definition());
        var exit = new Exit(run.pocket().page(), returning ? "freight_return" : "freight_lift");
        Rule rule = returning ? FREIGHT_RETURN : wired ? ANNEX_TRIP : FREIGHT;
        if (!returning && !wired && OFFICE.equals(graph.environment(run.pocket().page()).definition())) {
            var targets = new java.util.HashSet<String>();
            if (FoundryGreybox.enabled()) targets.addAll(FoundryGreybox.IDS);
            if (Boolean.getBoolean("waterbucket_liminal.director_fixture")) targets.add("dev_transfer_chamber");
            if (targets.isEmpty()) return;
            rule = new Rule("freight_lift", Direction.FORWARD, 1, 6, FREIGHT.prerequisites(), targets, false);
        }
        var decision = graph.allocate(exit, rule, riders,
                footprints::containsKey, TRACE_DIRECTOR);
        if (TRACE_DIRECTOR) LOG.info("expedition={} seed={} exit={} decision={}", run.id(), run.seed(), exit,
                new com.google.gson.Gson().toJson(decision));
        if (decision.result() != Result.RESOLVED) return;
        var destination = graph.environment(decision.connection().destination());
        if ((destination.generation() == Generation.ALLOCATED || destination.generation() == Generation.FAILED)
                && !footprints.containsKey(destination.region())) {
            prepareDestination(run, destination);
        }
        var readiness = graph.canTraverse(exit, riders);
        if (readiness == Result.RESOLVED && ready.containsKey(destination.region())) {
            cab.pending = null;
            closeCab(run, cab, destination.region(), exit);
        } else if (readiness == Result.NOT_READY && graph.environment(destination.region().page()).generation() == Generation.PREPARING) {
            cab.pending = new PendingDeparture(exit, destination.region(), player.getUUID());
        }
    }

    private Set<UUID> boardedRiders(Run group, Pocket source, FloorPlan plan) {
        var riders = new HashSet<UUID>();
        for (var player : online(group)) {
            if (player.isAlive() && !player.isSpectator() && !player.hasDisconnected() && boarded(player, source, plan)) {
                riders.add(player.getUUID());
            }
        }
        return riders;
    }

    private void prepareDestination(Run group, ExpeditionDirector.Environment destination) {
        var graph = graphs.get(group.id());
        var definition = environmentRegistry.get(destination.definition());
        boolean greybox = FoundryGreybox.enabled() && FoundryGreybox.supports(definition.generator());
        if (!greybox && !Set.of("commercial_office", DirectorFixture.GENERATOR).contains(definition.generator())) {
            graph.generation(destination.region().page(), Generation.FAILED);
            save();
            LOG.error("No world generator for expedition {} definition {}", group.id(), definition.id());
            return;
        }
        var footprint = new Footprint(destination.region(), destination.seed(), destination.depth(),
                group.forcedCorruption(), group.forcedAnomaly(), corruption, anomalies,
                dev.waterbucket.liminal.generation.OfficeArchitecture.VERSION,
                ANNEX.equals(definition.id()) || greybox || DirectorFixture.GENERATOR.equals(definition.generator()), Set.of(), definition.generator());
        prepareFloor(group.id(), footprint, () -> LOG.info("expedition={} prepared region={}", group.id(), destination.region()),
                () -> clean(List.of(destination.region()), () -> {}));
    }

    private void useLegacyLift(ServerPlayer player, Run run, FloorPlan plan, OfficeFloor office,
                               OfficeObjective.Control control) {
        var gate = liftGate(run.pocket(), plan, plan.exit());
        if (control == OfficeObjective.Control.CALL) {
            if (!level.isEmptyBlock(gate)) office.doors(plan.exit(), true);
            return;
        }
        // Restored legacy office hardware remains callable without allocating another office family.
        if (graphs.containsKey(run.id()) || run.depth() == Integer.MAX_VALUE || !level.isEmptyBlock(gate)) return;
        var passengers = online(run).stream().filter(member -> member.isAlive() && !member.isSpectator()).toList();
        if (passengers.contains(player) && passengers.stream().allMatch(member -> member.serverLevel() == level
                && plan.objective().inCabin(plan, member.getX() - run.pocket().x(), member.getY() - Pocket.BASE_Y,
                member.getZ() - run.pocket().z()))) {
            office.doors(plan.exit(), false);
            rebuild(run, run.depth() + 1, run.forcedCorruption(), run.forcedAnomaly());
        }
    }

    private static final net.minecraft.server.level.TicketType LIFT_MOTION_TICKET =
            new net.minecraft.server.level.TicketType(1200, false, net.minecraft.server.level.TicketType.TicketUse.LOADING);

    private record LiftKey(Pocket pocket, int room) {}

    private record LiftMotion(FloorPlan floor, int step, int direction, Runnable completed, Runnable obstructed,
                              List<net.minecraft.world.level.ChunkPos> chunks) {
        private static final int STEPS = 16;

        private double opening(int position) {
            double time = position / (double) STEPS;
            return time * time * (3 - 2 * time);
        }
    }

    private void moveLift(Pocket pocket, FloorPlan plan, int room, boolean open, Runnable completed) {
        moveLift(pocket, plan, room, open, completed, () -> {});
    }

    private void moveLift(Pocket pocket, FloorPlan plan, int room, boolean open, Runnable completed, Runnable obstructed) {
        var key = new LiftKey(pocket, room);
        if (liftMotions.containsKey(key)) return;
        var gate = OfficeObjective.doors(plan, room).getFirst();
        int chunkZ = (pocket.z() + gate.z()) >> 4;
        int firstX = (pocket.x() + gate.x() - 1) >> 4;
        int lastX = (pocket.x() + gate.x() + 2) >> 4;
        var chunks = new ArrayList<net.minecraft.world.level.ChunkPos>(2);
        for (int chunkX = firstX; chunkX <= lastX; chunkX++) {
            var chunk = new net.minecraft.world.level.ChunkPos(chunkX, chunkZ);
            chunks.add(chunk);
            level.getChunkSource().addTicketWithRadius(LIFT_MOTION_TICKET, chunk, 0);
        }
        liftMotions.put(key, new LiftMotion(plan, open ? 0 : LiftMotion.STEPS, open ? 1 : -1, completed, obstructed, chunks));
        machinery(level, new BlockPos(pocket.x() + gate.x(), Pocket.BASE_Y + 1, pocket.z() + gate.z()),
                open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, NoiseHistory.Category.DOOR, .65f, .74f);
    }

    private void tickLiftDoors() {
        if (liftMotions.isEmpty()) return;
        var callbacks = new ArrayList<Runnable>();
        for (var iterator = liftMotions.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var key = entry.getKey();
            var motion = entry.getValue();
            if (ready.get(key.pocket()) != motion.floor() || !footprints.containsKey(key.pocket())) {
                releaseLiftChunks(motion);
                iterator.remove();
                continue;
            }
            if (motion.chunks().stream().anyMatch(chunk -> !level.hasChunk(chunk.x, chunk.z))) continue;
            int next = motion.step() + motion.direction();
            var gate = liftGate(key.pocket(), motion.floor(), key.room());
            var doorway = new net.minecraft.world.phys.AABB(gate.getX(), gate.getY(), gate.getZ() + .44,
                    gate.getX() + 2, gate.getY() + 2.22, gate.getZ() + .64);
            boolean obstructed = next == 0 && !level.getEntities((net.minecraft.world.entity.Entity) null, doorway,
                    entity -> entity.isAlive() && !entity.isSpectator()).isEmpty();
            if (obstructed || !LiftFurniture.step(level, motion.floor(), key.pocket(), key.room(),
                    motion.opening(motion.step()), motion.opening(next))) {
                machinery(level, gate, SoundEvents.IRON_DOOR_OPEN, NoiseHistory.Category.DOOR, .65f, .74f);
                if (motion.step() == LiftMotion.STEPS) {
                    releaseLiftChunks(motion);
                    iterator.remove();
                    callbacks.add(motion.obstructed());
                } else {
                    entry.setValue(new LiftMotion(motion.floor(), motion.step(), 1, motion.obstructed(),
                            motion.obstructed(), motion.chunks()));
                }
            } else if (next == 0 || next == LiftMotion.STEPS) {
                if (next == 0) machinery(level, gate, SoundEvents.IRON_TRAPDOOR_CLOSE,
                        NoiseHistory.Category.DOOR, .46f, .86f);
                releaseLiftChunks(motion);
                iterator.remove();
                callbacks.add(motion.completed());
            } else {
                entry.setValue(new LiftMotion(motion.floor(), next, motion.direction(), motion.completed(),
                        motion.obstructed(), motion.chunks()));
            }
        }
        callbacks.forEach(Runnable::run);
    }

    private void releaseLiftChunks(LiftMotion motion) {
        for (var chunk : motion.chunks()) {
            boolean shared = liftMotions.values().stream().anyMatch(other -> other != motion && other.chunks().contains(chunk));
            if (!shared) level.getChunkSource().removeTicketWithRadius(LIFT_MOTION_TICKET, chunk, 0);
        }
    }

    private boolean onDeparture(ServerPlayer player, Run run, FloorPlan floor) {
        var exit = floor.rooms().get(floor.exit());
        return player.getBlockY() == Pocket.BASE_Y + 1
                && Math.abs(player.getBlockX() - run.pocket().x() - exit.x()) <= 1
                && Math.abs(player.getBlockZ() - run.pocket().z() - exit.z()) <= 1;
    }

    private void assist(ServerPlayer helper, ServerPlayer injured) {
        Run group = run(helper);
        if (group == null || !group.equals(run(injured)) || busy(group) || helper.isSpectator()
                || injured.isSpectator() || !helper.isAlive() || !injured.isAlive()
                || !helper.hasLineOfSight(injured) || helper.distanceToSqr(injured) > 9) return;
        if (!injured.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS)
                && injured.isCrouching() && helper.distanceToSqr(injured) <= 4) {
            offerHand(helper, injured, group);
            return;
        }
        Flashlight donor = Flashlight.read(helper);
        if (physical.kit(helper) != null && physical.kit(helper).type(0) == 2 && donor.aid() > 0) {
            if (injured.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS)) {
                startTreatment(helper, injured, group, FieldTarget.key(resolveTarget(helper, group)));
                return;
            } else {
                Flashlight recipient = Flashlight.read(injured);
                if (recipient.aid() != 0) return;
                var source = physical.kit(helper);
                var target = physical.kit(injured);
                if (!canHandle(helper, group) || !canHandle(injured, group) || physical.active(injured)
                        || source.type(0) != 2 || !source.transferTo(0, target)) return;
                physical.changed(helper);
                physical.changed(injured);
            }
            sendStatus(helper, group);
            sendStatus(injured, group);
        } else {
            Stalker.stabilize(injured);
        }
    }

    private record Offer(UUID peer, UUID item, long expires) {}
    private final Map<UUID, Offer> handoffs = new HashMap<>();

    private void offerHand(ServerPlayer player, ServerPlayer peer, Run group) {
        if (!canHandle(player, group) || !canHandle(peer, group)
                || physical.active(player) || physical.active(peer)) return;
        UUID id = player.getUUID(), other = peer.getUUID();
        long now = level.getGameTime();
        var hand = physical.kit(player);
        var opposite = physical.kit(peer);
        var offer = new Offer(other, hand.id(0), now + 30);
        handoffs.put(id, offer);
        var prior = handoffs.get(other);
        if (prior == null || !prior.peer().equals(id) || prior.expires() <= now
                || !Objects.equals(prior.item(), opposite.id(0))
                || (offer.item() == null) == (prior.item() == null)) return;
        var facing = resolveTarget(peer, group);
        if (facing == null || facing.teammate() != player || !peer.hasLineOfSight(player)) return;
        handoffs.remove(id);
        handoffs.remove(other);
        ServerPlayer giver = offer.item() == null ? peer : player;
        ServerPlayer receiver = giver == player ? peer : player;
        var source = physical.kit(giver);
        int type = source.type(0);
        if (!source.handTo(giver == player ? offer.item() : prior.item(), physical.kit(receiver))) return;
        if (type == 0) flashlights.remove(giver.getUUID());
        if (type == 1) lowerCamera(giver.getUUID());
        // Both kits are already in their final state before the first journal write.
        physical.changed(giver);
        physical.changed(receiver);
        sendStatus(giver, group);
        sendStatus(receiver, group);
    }

    private static final int TREATMENT_TICKS = 30;
    private record Treatment(UUID expedition, int depth, UUID patient, FieldTarget.Key target,
                             float health, long completesAt) {}
    private final Map<UUID, Treatment> treatments = new HashMap<>();
    private final Map<UUID, PrimaryInput> primaryInputs = new HashMap<>();

    private void clearInteraction(UUID id) {
        handoffs.remove(id);
        primaryInputs.remove(id);
        treatments.remove(id);
    }

    private boolean canInteract(ServerPlayer player, Run run) {
        return run != null && floor(run) != null && !busy.contains(run.pocket().slot())
                && player.serverLevel() == level && player.isAlive() && !player.isSpectator()
                && !player.isCreative() && !run.dead().contains(player.getUUID())
                && run.pocket().contains(player.getX(), player.getY(), player.getZ());
    }

    private void tickTreatments() {
        treatments.entrySet().removeIf(entry -> {
            UUID id = entry.getKey();
            Treatment treatment = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) return true;
            Run run = run(player);
            if (!canInteract(player, run) || !run.id().equals(treatment.expedition())
                    || run.depth() != treatment.depth() || physical.kit(player).type(0) != 2 || inTransit(run, id)
                    || !primaryInputs.get(id).held() || player.hurtTime > 0 || player.getHealth() < treatment.health()
                    || !Objects.equals(treatment.target(), FieldTarget.key(resolveTarget(player, run)))) return true;
            ServerPlayer patient = server.getPlayerList().getPlayer(treatment.patient());
            Flashlight supplies = Flashlight.read(player);
            if (patient == null || !canInteract(patient, run) || !run.equals(run(patient)) || patient.hurtTime > 0
                    || supplies.aid() == 0 || !needsTreatment(patient)
                    || (patient != player && !patient.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS))) return true;
            if (level.getGameTime() < treatment.completesAt()) return false;
            if (Stalker.treat(patient)) {
                supplies.useAid().save(player);
                sendStatus(player, run);
            }
            return true;
        });
    }

    private void startTreatment(ServerPlayer player, ServerPlayer patient, Run run, FieldTarget.Key target) {
        if (needsTreatment(patient) && player.hurtTime == 0 && patient.hurtTime == 0) {
            treatments.put(player.getUUID(), new Treatment(run.id(), run.depth(), patient.getUUID(), target,
                    player.getHealth(), level.getGameTime() + TREATMENT_TICKS));
        }
    }

    private static boolean needsTreatment(ServerPlayer player) {
        return player.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS)
                || player.getHealth() < player.getMaxHealth();
    }

    private boolean canHandle(ServerPlayer player, Run run) {
        boolean falling = !player.onGround() && (player.fallDistance > .35 || player.getDeltaMovement().y < -.22);
        return canInteract(player, run) && !inTransit(run, player.getUUID()) && player.hurtTime == 0
                && !falling && !player.isPassenger() && !player.isFallFlying() && !player.isSwimming()
                && !player.isSleeping() && !treatments.containsKey(player.getUUID()) && physical.kit(player) != null;
    }

    private void moveEquipment(ServerPlayer player, dev.waterbucket.liminal.network.KitMessage.Move move) {
        Run run = run(player);
        if (!canHandle(player, run) || physical.active(player)) return;
        var kit = physical.kit(player);
        if (move.from() == 0 && kit.type(0) == PhysicalKit.RADIO
                && move.to() >= KitMessage.RADIO_PULSE && move.to() <= KitMessage.RADIO_CELL) {
            if (!physical.current(player, move) || !move.item().equals(kit.id(0)) || !physical.allowUse(player)) return;
            if (move.to() == KitMessage.RADIO_PULSE) {
                if (kit.radioOn(0)) transmit(player, run);
                return;
            }
            if (move.to() == KitMessage.RADIO_CELL ? !kit.exchangeRadioCell() : !kit.switchRadio()) return;
            physical.changed(player);
            sendStatus(player, run);
            emit(run, player, player.getEyePosition(), NoiseHistory.Category.ITEM, LiminalSounds.RELAY_CLICK,
                    SoundSource.PLAYERS, .38f, kit.radioOn(0) ? 1.6f : .8f);
            return;
        }
        if (move.from() == 1 && move.to() == -2 && move.item().equals(kit.id(1)) && kit.type(1) == 0) {
            if (!physical.current(player, move) || !physical.allowUse(player)) return;
            if (!flashlights.remove(player.getUUID()) && kit.charge() > 0) flashlights.add(player.getUUID());
            physical.changed(player);
            sendStatus(player, run);
            return;
        }
        physical.request(player, run, move);
    }

    // A keyed call pulse, not a location broadcast. Audio originates at each
    // receiving speaker so nearby listeners and residents can also hear it.
    private void transmit(ServerPlayer sender, Run source) {
        emit(source, sender, sender.getEyePosition(), NoiseHistory.Category.ITEM,
                LiminalSounds.RELAY_CLICK, SoundSource.PLAYERS, .24f, 1.2f);
        var graph = graphs.get(source.id());
        for (var peer : online(source)) {
            if (peer == sender || peer.serverLevel() != level || !peer.isAlive() || peer.isSpectator()
                    || peer.hasDisconnected() || physical.kit(peer) == null || physical.kit(peer).receiver() < 0) continue;
            Run dest = run(peer);
            if (dest == null || floor(dest) == null || inTransit(dest, peer.getUUID())) continue;
            float gain;
            if (dest.pocket().equals(source.pocket())) {
                double distance = sender.distanceTo(peer);
                if (distance >= 64) continue;
                var path = acoustics(source).perceive(level, peer.getEyePosition(), sender.getEyePosition(), 1);
                gain = (float) (1 - distance / 64) * (.55f + .45f * path.brightness());
            } else {
                if (graph == null || !graph.freightLinked(source.pocket().page(), dest.pocket().page())
                        || !footprints.get(source.pocket()).mainPower() || !footprints.get(dest.pocket()).mainPower()) continue;
                double distance = sender.position().distanceTo(Vec3.atCenterOf(landingGate(source.pocket())))
                        + peer.position().distanceTo(Vec3.atCenterOf(landingGate(dest.pocket())));
                gain = .65f * (float) (1 - distance / 36);
            }
            if (gain < .12f) continue;
            boolean weak = gain < .35f;
            emit(dest, peer, peer.getEyePosition(), NoiseHistory.Category.VOICE,
                    weak ? LiminalSounds.RELAY_CLICK : LiminalSounds.office("terminal_chime"),
                    SoundSource.PLAYERS, .24f + .36f * gain, weak ? .7f + level.random.nextFloat() : 1.6f);
        }
    }

    private void supplyAction(ServerPlayer player, SupplyAction action) {
        Run run = run(player);
        UUID id = player.getUUID();
        if (action.mode() == SupplyAction.Mode.PRIMARY_RELEASE) {
            var input = primaryInputs.get(id);
            if (input != null) input.release();
            handoffs.remove(id);
            treatments.remove(id);
            return;
        }
        if (!canInteract(player, run)) return;
        if (physical.active(player) || inTransit(run, id) || physical.kit(player) == null) return;
        EquipmentSlot slot = EquipmentSlot.selected(player);
        if (action.mode() == SupplyAction.Mode.MAINTENANCE && physical.kit(player).type(0) != 0) return;
        switch (action.mode()) {
            case CAMERA_MODE -> {
                if (slot != EquipmentSlot.CAMERA || !raisedCameras.contains(id)) return;
                if (CameraMode.seconds(player) == 0) {
                    return;
                }
                cameraModes.put(id, cameraModes.getOrDefault(id, CameraMode.STANDARD).next());
                sendStatus(player, run);
            }
            case EQUIP_LIGHT, EQUIP_CAMERA, EQUIP_DRESSING, NEXT, PREVIOUS ->
                    selectEquipment(player, run, slot, action.mode());
            case PRIMARY_PRESS -> {
                if (!primaryInputs.computeIfAbsent(id, ignored -> new PrimaryInput()).press(level.getGameTime())) return;
                primaryAction(player, run, slot, action.target());
            }
            case MAINTENANCE -> {
                if (slot != EquipmentSlot.FLASHLIGHT) return;
                physical.syncSupplies(player);
                if (!physical.kit(player).replaceLightCell()) return;
                physical.changed(player);
                player.playNotifySound(LiminalSounds.RELAY_CLICK, SoundSource.PLAYERS, .5f, 1);
                sendStatus(player, run);
            }
            case PRIMARY_RELEASE -> { }
        }
    }

    private void lowerCamera(UUID id) {
        raisedCameras.remove(id);
        cameraModes.remove(id);
    }

    private void selectEquipment(ServerPlayer player, Run run, EquipmentSlot slot, SupplyAction.Mode mode) {
        boolean dressingAvailable = Flashlight.read(player).aid() > 0;
        EquipmentSlot next = switch (mode) {
            case EQUIP_LIGHT -> EquipmentSlot.FLASHLIGHT;
            case EQUIP_CAMERA -> EquipmentSlot.CAMERA;
            case EQUIP_DRESSING -> EquipmentSlot.DRESSING;
            case NEXT -> slot.step(1, dressingAvailable);
            case PREVIOUS -> slot.step(-1, dressingAvailable);
            default -> throw new IllegalArgumentException("Expected a selection action");
        };
        if (next == EquipmentSlot.DRESSING && !dressingAvailable) return;
        var kit = physical.kit(player);
        if (kit.type(PhysicalKit.RIGHT) == next.ordinal() || !physical.allowUse(player)) return;
        boolean wheel = mode == SupplyAction.Mode.NEXT || mode == SupplyAction.Mode.PREVIOUS;
        if (!(wheel ? kit.cycleTo(next.ordinal()) : kit.select(next.ordinal()))) return;
        physical.changed(player);
        UUID id = player.getUUID();
        treatments.remove(id);
        next.equip(player);
        flashlights.remove(id);
        if (slot == EquipmentSlot.CAMERA) lowerCamera(id);
        sendStatus(player, run);
    }

    private void primaryAction(ServerPlayer player, Run run, EquipmentSlot slot, FieldTarget.Key expected) {
        FieldTarget target = resolveTarget(player, run);
        if (!Objects.equals(expected, FieldTarget.key(target))) return;
        if (target != null && target.cabinet() != null && physical.repairTray(run.id(), target.cabinet())) return;
        if (target != null) {
            switch (target.kind()) {
                case PANEL, PLANT -> useOfficeControl(player, target.block());
                case LOCKED_DOOR -> {
                    if (FieldTarget.furnitureDoor(player, target.block()) != null) {
                        machinery(level, target.block(), SoundEvents.IRON_TRAPDOOR_CLOSE,
                                NoiseHistory.Category.DOOR, .28f, 1.35f);
                    }
                }
                case CACHE -> collectCache(player, run);
                case COMPONENT -> {
                    if (dev.waterbucket.liminal.foundation.Interactive.toggle(level,target.cabinet()))
                        machinery(level,target.block(),SoundEvents.BARREL_OPEN,NoiseHistory.Category.ITEM,.3f,.88f);
                }
                case DRAWER -> {
                    boolean closing = dev.waterbucket.liminal.foundation.Drawer.row(target.cabinet()) != 0;
                    if (dev.waterbucket.liminal.foundation.Drawer.toggle(level, target.cabinet(), target.row())) {
                        machinery(level, target.block(), closing ? SoundEvents.BARREL_CLOSE : SoundEvents.BARREL_OPEN,
                                NoiseHistory.Category.ITEM, .4f, .86f);
                    }
                }
                case CELL, TRAY -> {
                    if (!physical.exchangeTray(player, run, target.cabinet(), target.row(), target.kind() == FieldTarget.Kind.CELL)) return;
                    sendStatus(player, run);
                    machinery(level, target.block(), SoundEvents.ITEM_PICKUP, NoiseHistory.Category.ITEM, .24f, .72f);
                }
                case TEAMMATE -> {
                    if (target.teammate() instanceof ServerPlayer injured) assist(player, injured);
                }
                case DOOR -> {
                    var state = level.getBlockState(target.block());
                    if (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door) {
                        door.setOpen(player, level, state, target.block(),
                                !state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN));
                    } else {
                        var door = FieldTarget.furnitureDoor(player, target.block());
                        if (door == null) return;
                        boolean closing = dev.waterbucket.liminal.foundation.SharedFurniture.isOpenOfficeDoor(door);
                        if (dev.waterbucket.liminal.foundation.OfficeDoor.begin(level, door)) {
                            machinery(level, target.block(), closing ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_OPEN,
                                    NoiseHistory.Category.DOOR, .85f, .94f);
                        }
                    }
                }
            }
            return;
        }
        if (physical.kit(player).type(0) != slot.ordinal()) return;
        UUID id = player.getUUID();
        Flashlight light = Flashlight.read(player);
        switch (slot) {
            case CAMERA -> {
                if (raisedCameras.contains(id)) lowerCamera(id);
                else if (CameraMode.seconds(player) > 0) raisedCameras.add(id);
                sendStatus(player, run);
            }
            case DRESSING -> {
                if (light.aid() > 0) startTreatment(player, player, run, null);
            }
            case FLASHLIGHT -> {
                boolean switchedOff = flashlights.remove(id);
                if (!switchedOff && light.charge() > 0) flashlights.add(id);
                if (switchedOff || light.charge() > 0) {
                    emit(run, player, player.position().add(0, 1, 0), NoiseHistory.Category.ITEM,
                            LiminalSounds.RELAY_CLICK, SoundSource.PLAYERS, .45f, switchedOff ? 1.05f : 1.25f);
                } else {
                }
                sendStatus(player, run);
            }
        }
    }

    private FieldTarget resolveTarget(ServerPlayer player, Run run) {
        BlockPos cache = physical.cacheClaimed(run, Flashlight.read(player))
                ? null : RoomView.cacheAt(run.pocket().x(), run.pocket().z(), floor(run));
        return FieldTarget.resolve(player, cache);
    }

    private void collectCache(ServerPlayer player, Run run) {
        Flashlight supplies = Flashlight.read(player);
        boolean medical = (RoomView.cacheSeed(floor(run)) >>> 16 & 3) == 0;
        if (physical.cacheClaimed(run, supplies) || !physical.claimCache(run, physical.kit(player), medical)) return;
        physical.changed(player);
        player.playNotifySound(LiminalSounds.RELAY_CLICK, SoundSource.PLAYERS, .4f, .9f);
        sendStatus(player, run);
    }

    private void updateFlashlight(ServerPlayer player) {
        Flashlight old = Flashlight.read(player);
        Flashlight light = flashlights.contains(player.getUUID()) ? old.drain() : old;
        if (light.charge() == 0) flashlights.remove(player.getUUID());
        if (light != old) light.save(player);
    }

    private void sendStatus(ServerPlayer player, Run run) {
        if (run != null && !run.dead().contains(player.getUUID())) {
            physical.enter(player, run);
            physical.syncSupplies(player);
        }
        sendRoomView(player, run);
        if (!ServerPlayNetworking.canSend(player, ExpeditionStatus.TYPE)) return;
        UUID id = player.getUUID();
        Flashlight light = Flashlight.read(player);
        ExpeditionStatus status = run == null ? ExpeditionStatus.WAITING : new ExpeditionStatus(run.depth(),
                exposure.getOrDefault(id, Exposure.CLEAR).seconds(), run.dead().contains(id),
                flashlights.contains(id) && light.charge() > 0, light.percent(), light.spares(), light.aid(),
                ballastFaults.getOrDefault(run.pocket(), 0L) > level.getGameTime(),
                footprints.containsKey(run.pocket()) && footprints.get(run.pocket()).office()
                        && !footprints.get(run.pocket()).mainPower(), inArrival(run, id),
                physical.kit(player) == null ? -1 : physical.kit(player).type(0),
                cameraModes.getOrDefault(id, CameraMode.STANDARD), CameraMode.percent(player), physical.cacheClaimed(run, light), raisedCameras.contains(id));
        int slot = status.selectedSlot();
        int appearance = status.depth() < 0 || status.dead() || (slot == 2 && status.aid() == 0) ? -1 : slot;
        Integer former = visibleEquipment.put(id, appearance);
        if (former == null || former != appearance) {
            for (ServerPlayer viewer : PlayerLookup.tracking(player)) sendEquipmentAppearance(viewer, player, appearance);
        }
        if (!status.equals(sentStatus.get(id))) {
            ServerPlayNetworking.send(player, status);
            sentStatus.put(id, status);
        }
    }

    private void sendEquipmentAppearance(ServerPlayer viewer, ServerPlayer player, int slot) {
        if (!ServerPlayNetworking.canSend(viewer, FieldAppearance.TYPE)) return;
        Run group = run(player);
        Run other = run(viewer);
        if (slot >= 0 && (group == null || other == null || !group.id().equals(other.id()))) return;
        ServerPlayNetworking.send(viewer, new FieldAppearance(player.getId(), slot));
    }

    private void sendRoomView(ServerPlayer player, Run run) {
        if (!ServerPlayNetworking.canSend(player, RoomView.TYPE)) return;
        FloorPlan floor = run == null || player.serverLevel() != level ? null : floor(run);
        UUID id = player.getUUID();
        if (sentRooms.containsKey(id) && sentRooms.get(id) == floor) return;
        var view = floor == null ? RoomView.EMPTY : RoomView.of(run.pocket().x(), run.pocket().z(), floor,
                run.id(), floor.seed(), footprints.get(run.pocket()).geometryVersion());
        ServerPlayNetworking.send(player, view);
        sentRooms.put(id, floor);
    }

    private record Checkpoint(Pocket pocket, BlockPos position) {}
    private record RetirementRetry(Pocket pocket, long at) {}

    private void survival(ServerPlayer player) {
        int blockLight = level.getBrightness(LightLayer.BLOCK, player.blockPosition());
        Exposure previous = exposure.getOrDefault(player.getUUID(), Exposure.CLEAR);
        Exposure status = previous.update(blockLight);
        exposure.put(player.getUUID(), status);
        if (status.warning() && !previous.warning()) {
            player.playNotifySound(LiminalSounds.EXPOSURE, SoundSource.AMBIENT, .5f, 1);
        }
        if (survivalRules.lethalDarkness() && status.damaging()) {
            player.hurtServer(level, level.damageSources().magic(), 2);
        }
    }
}
