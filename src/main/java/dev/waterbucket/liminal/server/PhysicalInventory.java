package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.expedition.Expeditions.Run;
import dev.waterbucket.liminal.network.KitMessage;
import dev.waterbucket.liminal.survival.*;
import java.util.*;
import dev.waterbucket.liminal.foundation.Drawer;
import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import net.minecraft.core.BlockPos;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;

/** The journal owns both ends of every ground transfer. Minecraft items are display proxies only. */
final class PhysicalInventory {
    private static final String FILE = "physical-equipment.json";
    private static final int DURATION = Math.clamp(Integer.getInteger("waterbucket_liminal.transfer_ticks", 8), 2, 100);
    private record Ground(UUID expedition, UUID owner, PhysicalKit kit, double x, double y, double z, int type) {}
    private static final class Journal {
        int schema = 1;
        Set<UUID> provisioned = new HashSet<>();
        Map<UUID, FreightFeed.Bay> bays = new HashMap<>();
        Map<UUID, Map<UUID, PhysicalKit>> trays = new HashMap<>();
        // Chunk snapshots can lag the journal across a crash. Old saves lack
        // row information, so retain their marker until a recorded transfer.
        Map<UUID, Map<UUID, Integer>> trayRows = new HashMap<>();
        Map<UUID, PhysicalKit> kits = new HashMap<>();
        Map<UUID, Ground> drops = new HashMap<>();
        Map<UUID, Set<Long>> claimedCaches = new HashMap<>();
        Set<UUID> issued = new HashSet<>();
        Map<UUID, Set<UUID>> emptied = new HashMap<>();
    }
    private record Action(UUID expedition, int page, KitMessage.Move request, EquipmentAction timeline, UUID target, int itemType) {}
    private final Journal journal;
    private final ExpeditionStore store;
    private final ServerLevel level;
    private final Map<UUID, Long> revisions = new HashMap<>();
    private final Map<UUID, Action> pending = new HashMap<>();
    private long sequence = System.currentTimeMillis();
    private long packets;
    private long bytes;
    private final Map<UUID, Long> nextUse = new HashMap<>();

    PhysicalInventory(ExpeditionStore store, ServerLevel level) {
        this.store = store;
        this.level = level;
        journal = store.read(FILE, Journal.class, new Journal());
        if (journal.schema != 1) throw new IllegalStateException("Unknown equipment journal");
        var identities = new HashSet<UUID>();
        for (var bay : journal.bays.values()) if (bay.battery != null) validate(bay.battery, identities);
        for (var trays : journal.trays.values()) for (var kit : trays.values()) validate(kit, identities);
        for (var kit : journal.kits.values()) validate(kit, identities);
        for (var drop : journal.drops.values()) validate(drop.kit, identities);
    }

    private static void validate(PhysicalKit kit, Set<UUID> identities) {
        if (!kit.valid()) throw new IllegalStateException("Invalid physical kit in equipment journal");
        if (kit.find(PhysicalKit.RADIO) >= 0 && !EquipmentModels.RADIO_PREVIEW)
            throw new IllegalStateException("Radio preview save requires matching radioPreview resources");
        for (int slot = 0; slot < PhysicalKit.SIZE; slot++) {
            UUID installed = kit.installedCell(slot);
            if (installed != null && !identities.add(installed))
                throw new IllegalStateException("Installed cell has two owners: " + installed);
            UUID id = kit.id(slot);
            if (id != null && !identities.add(id)) throw new IllegalStateException("Equipment has two owners: " + id);
        }
    }

    boolean allowUse(ServerPlayer player) {
        long now = level.getGameTime();
        if (now < nextUse.getOrDefault(player.getUUID(), 0L)) return false;
        nextUse.put(player.getUUID(), now + 3);
        return true;
    }

    void save() { store.write(FILE, journal); }

    PhysicalKit kit(ServerPlayer player) { return journal.kits.get(player.getUUID()); }

    void enter(ServerPlayer player, Run run) {
        UUID owner = player.getUUID();
        if (revisions.containsKey(owner)) return;
        var kit = kit(player);
        if (kit == null) {
            var old = Flashlight.read(player);
            kit = PhysicalKit.migrate(EquipmentSlot.selected(player).ordinal(), old.charge(), old.spares(), old.aid());
            kit.cameraCharge(CameraMode.seconds(player));
            journal.kits.put(owner, kit);
        }
        if (run.roster().leader().equals(owner) && journal.issued.add(run.id())
                && !Boolean.getBoolean("waterbucket_liminal.no_starting_pack")) {
            kit.startPack();
            if (EquipmentModels.RADIO_PREVIEW) kit.stockRadios();
        }
        changed(player);
    }

    void changed(ServerPlayer player) {
        var kit = kit(player);
        var old = Flashlight.read(player);
        new Flashlight(kit.charge(), kit.spares(), kit.aid(), old.cacheExpedition(), old.cacheDepth()).save(player);
        CameraMode.restore(player, kit.cameraCharge());
        int right = kit.type(0);
        if (right >= 0 && right <= 2) EquipmentSlot.values()[right].equip(player);
        revisions.put(player.getUUID(), ++sequence);
        save();
        send(player, player);
        for (var viewer : PlayerLookup.tracking(player)) send(viewer, player);
    }

    FreightFeed.Bay bay(UUID expedition, FreightFeed feed) {
        return journal.bays.computeIfAbsent(expedition, ignored -> feed.initial());
    }

    boolean needsStockMigration(UUID run) { return !journal.provisioned.contains(run); }

    // Called before workshop placement, never from an interaction. Repeated
    // preparation must preserve returned cells and already collected stock.
    void provision(UUID run, Map<BlockPos, List<FurnitureInstance>> cells) {
        stockTrays(run, cells);
        finishProvisioning(run);
    }

    void finishProvisioning(UUID run) {
        journal.provisioned.add(run);
        save();
    }

    void stockTrays(UUID run, Map<BlockPos, List<FurnitureInstance>> cells) {
        var taken = journal.emptied.getOrDefault(run, Set.of());
        for (var entry : cells.entrySet()) for (var cabinet : entry.getValue()) {
            if (!entry.getKey().equals(cabinet.anchor())
                    || (Drawer.count(cabinet)==0 && !dev.waterbucket.liminal.foundation.Interactive.tray(cabinet))
                    || taken.contains(cabinet.id())) continue;
            int row = cabinet.components().getIntOr(DrawerLoot.CELL,0);
            if (!DrawerLoot.present(cabinet,row)) continue;
            var trays = journal.trays.computeIfAbsent(run, key -> new HashMap<>());
            if (!trays.containsKey(cabinet.id())) {
                trays.put(cabinet.id(), PhysicalKit.spareCell());
                journal.trayRows.computeIfAbsent(run, key -> new HashMap<>()).put(cabinet.id(), row);
            }
        }
    }

    // Repair only the visible marker. Never replay the transfer or use the
    // stale interaction packet against the corrected furniture revision.
    boolean repairTray(UUID run, FurnitureInstance cabinet) {
        var data = cabinet.components();
        if (!repairMarker(run, cabinet.id(), data)) return false;
        dev.waterbucket.liminal.foundation.SharedFurniture.setComponents(level, cabinet.anchor(), cabinet.id(), data);
        return true;
    }

    boolean repairMarker(UUID run, UUID id, net.minecraft.nbt.CompoundTag data) {
        int row = journal.emptied.getOrDefault(run, Set.of()).contains(id)
                ? 0 : journal.trayRows.getOrDefault(run, Map.of()).getOrDefault(id, -1);
        if (row < 0 || data.getIntOr(DrawerLoot.CELL, 0) == row) return false;
        if (row == 0) data.remove(DrawerLoot.CELL);
        else data.putInt(DrawerLoot.CELL, row);
        Drawer.touch(data);
        return true;
    }

    boolean exchangeTray(ServerPlayer player, Run run, dev.waterbucket.liminal.foundation.FurnitureInstance cabinet,
                         int row, boolean take) {
        if (active(player) || kit(player) == null || !Drawer.accessible(level,cabinet,row)) return false;
        var taken = journal.emptied.computeIfAbsent(run.id(), key -> new HashSet<>());
        var trays = journal.trays.computeIfAbsent(run.id(), key -> new HashMap<>());
        var data = cabinet.components();
        if (take) {
            if (taken.contains(cabinet.id()) || !DrawerLoot.present(cabinet,row)) return false;
            var contents = trays.get(cabinet.id());
            if (contents == null || !kit(player).receive(contents)) return false;
            trays.remove(cabinet.id());
            taken.add(cabinet.id());
            data.remove(dev.waterbucket.liminal.foundation.DrawerLoot.CELL);
        } else {
            int slot = kit(player).bestCell();
            if (slot < 0 || trays.containsKey(cabinet.id()) || data.contains(dev.waterbucket.liminal.foundation.DrawerLoot.CELL)) return false;
            trays.put(cabinet.id(), kit(player).extract(slot));
            taken.remove(cabinet.id());
            journal.trayRows.computeIfAbsent(run.id(), key -> new HashMap<>()).put(cabinet.id(), row);
            data.putInt(dev.waterbucket.liminal.foundation.DrawerLoot.CELL, row);
        }
        dev.waterbucket.liminal.foundation.Drawer.touch(data);
        changed(player);
        dev.waterbucket.liminal.foundation.SharedFurniture.setComponents(level, cabinet.anchor(), cabinet.id(), data);
        return true;
    }

    // Legacy rebuilds reuse pages at increasing depths. Director branches
    // can also have distinct pages at the same depth.
    private static long cacheKey(Run run) {
        return ((long) run.depth() << 32) | Integer.toUnsignedLong(run.pocket().page());
    }

    boolean cacheClaimed(Run run, Flashlight light) {
        return light.claimed(run.id(), run.depth())
                || journal.claimedCaches.getOrDefault(run.id(), Set.of()).contains(cacheKey(run));
    }

    boolean claimCache(Run run, PhysicalKit kit, boolean medical) {
        var claimed = journal.claimedCaches.computeIfAbsent(run.id(), key -> new HashSet<>());
        long key = cacheKey(run);
        if (claimed.contains(key) || !kit.supplies(kit.charge(), kit.spares() + (medical ? 0 : 1),
                kit.aid() + (medical ? 1 : 0))) return false;
        // The next changed() writes the item and its claim in one journal replacement.
        claimed.add(key);
        return true;
    }

    void syncSupplies(ServerPlayer player) {
        var kit = kit(player);
        if (kit == null || !revisions.containsKey(player.getUUID())) return;
        var light = Flashlight.read(player);
        if (light.spares() != kit.spares() || light.aid() != kit.aid()) {
            kit.supplies(light.charge(), light.spares(), light.aid());
            changed(player);
        } else if (kit.charge() != light.charge() || kit.cameraCharge() != CameraMode.seconds(player)) {
            kit.supplies(light.charge(), light.spares(), light.aid());
            kit.cameraCharge(CameraMode.seconds(player));
            save();
        }
    }

    void send(ServerPlayer viewer, ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(viewer, KitMessage.View.TYPE)) return;
        var kit = kit(player);
        boolean own = viewer == player;
        long revision = revisions.getOrDefault(player.getUUID(), 0L);
        int[] slots = new int[own ? 10 : 6];
        UUID[] ids = own ? new UUID[10] : null;
        for (int i = 0; i < slots.length; i++) {
            slots[i] = revision == 0 ? -1 : kit.type(i);
            if (own && slots[i] >= 0) ids[i] = kit.id(i);
        }
        ServerPlayNetworking.send(viewer, new KitMessage.View(player.getId(), revision, slots, ids));
        packets++;
        bytes += 9 + slots.length + net.minecraft.network.VarInt.getByteSize(player.getId());
        if (own) for (var id : ids) if (id != null) bytes += 16;
    }

    void sendHandling(ServerPlayer viewer, ServerPlayer player) {
        var action = pending.get(player.getUUID());
        if (action == null) return;
        var timeline = action.timeline();
        int elapsed = (int) Math.clamp(level.getGameTime() - timeline.started(), 0L, timeline.duration());
        sendHandling(viewer, new KitMessage.Handling(player.getId(), timeline.source(), timeline.destination(),
                action.itemType(), timeline.duration(), elapsed));
    }

    private static void sendHandling(ServerPlayer viewer, KitMessage.Handling action) {
        if (ServerPlayNetworking.canSend(viewer, KitMessage.Handling.TYPE)) {
            ServerPlayNetworking.send(viewer, action);
        }
    }

    private void stopHandling(ServerPlayer player) {
        var action = new KitMessage.Handling(player.getId(), -1, -1, -1, 0, 0);
        sendHandling(player, action);
        for (var viewer : PlayerLookup.tracking(player)) sendHandling(viewer, action);
    }

    boolean active(ServerPlayer player) { return pending.containsKey(player.getUUID()); }

    void hurt(ServerPlayer player) {
        cancelHandling(player);
        if (revisions.containsKey(player.getUUID()) && ServerPlayNetworking.canSend(player, KitMessage.Hurt.TYPE)) {
            ServerPlayNetworking.send(player, new KitMessage.Hurt(player.getId()));
        }
    }

    void cancelHandling(ServerPlayer player) {
        if (pending.remove(player.getUUID()) != null) stopHandling(player);
    }

    private UUID nearby(ServerPlayer player, Run run) {
        double distance = 6.25;
        UUID found = null;
        for (var entry : journal.drops.entrySet()) {
            var drop = entry.getValue();
            if (!drop.expedition.equals(run.id())) continue;
            if (level.getEntity(entry.getKey()) instanceof ItemEntity item && player.distanceToSqr(item) < distance
                    && player.hasLineOfSight(item)) {
                distance = player.distanceToSqr(item);
                found = entry.getKey();
            }
        }
        return found;
    }

    boolean current(ServerPlayer player, KitMessage.Move move) {
        return Objects.equals(revisions.get(player.getUUID()), move.revision());
    }

    void request(ServerPlayer player, Run run, KitMessage.Move move) {
        if (active(player) || !current(player, move)) return;
        if (move.from() < -1 || move.from() >= 10 || move.to() < -1 || move.to() >= 10) return;
        UUID target = null;
        if (move.from() == -1) {
            if (move.to() != -1 || (target = nearby(player, run)) == null) return;
        } else {
            var kit = kit(player);
            if (!move.item().equals(kit.id(move.from()))) return;
            if (move.to() >= 0 && !kit.canMove(move.from(), move.to())) return;
        }
        int itemType = target == null ? kit(player).type(move.from()) : journal.drops.get(target).type();
        var timeline = new EquipmentAction(move.from(), move.to(), level.getGameTime(), DURATION);
        pending.put(player.getUUID(), new Action(run.id(), run.pocket().page(), move, timeline, target, itemType));
        sendHandling(player, player);
        for (var viewer : PlayerLookup.tracking(player)) sendHandling(viewer, player);
    }

    boolean tick(ServerPlayer player, Run run, boolean allowed) {
        UUID owner = player.getUUID();
        var action = pending.get(owner);
        if (action == null) return false;
        var move = action.request;
        if (action.timeline.interrupted(allowed, run != null && action.expedition.equals(run.id())
                && run.pocket().page() == action.page, move.revision(), revisions.getOrDefault(owner, 0L))) {
            cancelHandling(player);
            return false;
        }
        if (action.timeline.phase(level.getGameTime()) != EquipmentAction.Phase.RELEASE) return false;
        pending.remove(owner);
        boolean moved = release(player, run, action);
        stopHandling(player);
        return moved;
    }

    private boolean release(ServerPlayer player, Run run, Action action) {
        var move = action.request;
        var kit = kit(player);
        if (action.target != null) {
            if (!action.target.equals(nearby(player, run))) return false;
            var drop = journal.drops.get(action.target);
            if (!kit.receive(drop.kit)) return false;
            journal.drops.remove(action.target);
            level.getEntity(action.target).discard();
        } else if (move.to() == -1) {
            if (!drop(player, run, move.from())) return false;
        } else if (!kit.move(move.from(), move.to())) return false;
        changed(player);
        return true;
    }

    private boolean drop(ServerPlayer player, Run run, int slot) {
        var kit = kit(player);
        int type = kit.type(slot);
        if (type < 0) return false;
        var detached = kit.extract(slot);
        if (detached == null) return false;
        var ground = new Ground(run.id(), player.getUUID(), detached, player.getX(), player.getY() + .15, player.getZ(), type);
        UUID id = UUID.randomUUID();
        journal.drops.put(id, ground);
        spawn(id, ground);
        return true;
    }

    private void spawn(UUID id, Ground ground) {
        var item = new ItemEntity(level, ground.x, ground.y, ground.z, EquipmentModels.physical(ground.type).copy());
        item.setUUID(id);
        item.setDeltaMovement(0, 0, 0);
        item.setNeverPickUp();
        item.setUnlimitedLifetime();
        item.setInvulnerable(true);
        item.addTag("liminal_equipment");
        level.addFreshEntity(item);
    }

    boolean hasDrop(UUID id) { return journal.drops.containsKey(id); }

    void maintain() {
        if (EquipmentModels.RADIO_PREVIEW) {
            boolean drained = false;
            for (var kit : journal.kits.values()) drained |= kit.drainRadios();
            for (var ground : journal.drops.values()) drained |= ground.kit().drainRadios();
            if (drained) save();
        }
        journal.drops.forEach((id, ground) -> {
            if (level.hasChunkAt(net.minecraft.core.BlockPos.containing(ground.x, ground.y, ground.z))
                    && level.getEntity(id) == null) spawn(id, ground);
        });
    }

    void leave(ServerPlayer player, Run run, boolean releasePack) {
        UUID owner = player.getUUID();
        cancelHandling(player);
        nextUse.remove(owner);
        if (!revisions.containsKey(owner)) return;
        syncSupplies(player);
        if (releasePack && run != null && kit(player).type(5) == 4) drop(player, run, 5);
        revisions.remove(owner);
        save();
        send(player, player);
        for (var viewer : PlayerLookup.tracking(player)) send(viewer, player);
    }

    // Recover body gear before destroying an expedition's container. Prefer the last carrier.
    private void recover(Run run, UUID owner, PhysicalKit detached) {
        if (detached == null) return;
        for (int slot = 0; slot < PhysicalKit.SIZE; slot++) {
            if (slot == PhysicalKit.BACK || detached.id(slot) == null) continue;
            if (detached.transferTo(slot, journal.kits.get(owner))) continue;
            for (UUID member : run.roster().members()) {
                if (detached.transferTo(slot, journal.kits.get(member))) break;
            }
        }
    }

    void retire(Run run) {
        for (UUID owner : run.roster().members()) {
            var kit = journal.kits.get(owner);
            if (kit != null) recover(run, owner, kit.extract(PhysicalKit.BACK));
            revisions.remove(owner);
            pending.remove(owner);
        }
        journal.drops.entrySet().removeIf(entry -> {
            if (!entry.getValue().expedition.equals(run.id())) return false;
            recover(run, entry.getValue().owner, entry.getValue().kit);
            var item = level.getEntity(entry.getKey());
            if (item != null) item.discard();
            return true;
        });
        journal.claimedCaches.remove(run.id());
        journal.issued.remove(run.id());
        journal.provisioned.remove(run.id());
        journal.emptied.remove(run.id());
        journal.bays.remove(run.id());
        journal.trays.remove(run.id());
        journal.trayRows.remove(run.id());
        save();
    }

    void report() {
        if (Boolean.getBoolean("waterbucket_liminal.trace_director")) {
            System.out.printf("EQUIPMENT_SYNC packets=%d payloadBytes=%d%n", packets, bytes);
        }
    }
}
