package dev.waterbucket.liminal.survival;

import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

/**
 * Server-thread physical ledger. The enclosing player or ground record owns the kit.
 * Stored items are children of the single pack at BACK and travel with its UUID.
 * Position and type indices are part of the save and network format.
 */
public final class PhysicalKit {
    public static final int RIGHT = 0, LEFT = 1, LEFT_BELT = 2, RIGHT_BELT = 3, SHOULDER = 4, BACK = 5;
    public static final int CARGO = 6, SIZE = 10;
    public static final int FLASHLIGHT = 0, CAMERA = 1, DRESSING = 2, CELL = 3, PACK = 4, RADIO = 5;
    private static final int[] PLACEMENT = {LEFT_BELT, RIGHT_BELT, SHOULDER, BACK, 6, 7, 8, 9, RIGHT, LEFT};

    public enum Hands { NONE, ONE, BOTH, RIGHT, LEFT, HELD }

    public record Definition(String name, int capacity, int maximum, int... anchors) {
        public boolean fits(int slot) {
            for (int anchor : anchors) if (anchor == slot) return true;
            return false;
        }
    }

    private static final Definition[] TYPES = {
            new Definition("flashlight", 480, 1, RIGHT, LEFT, LEFT_BELT, RIGHT_BELT, SHOULDER),
            new Definition("camcorder", 240, 1, RIGHT, LEFT, SHOULDER),
            new Definition("dressing", 0, 1, RIGHT, LEFT, LEFT_BELT, RIGHT_BELT),
            new Definition("cell", 480, 2, RIGHT, LEFT, LEFT_BELT, RIGHT_BELT),
            new Definition("backpack", 0, 1, BACK),
            new Definition("radio", 0, 1, RIGHT, LEFT, LEFT_BELT, RIGHT_BELT)
    };

    private record Item(UUID id, int type, int charge, int condition, int orientation, Item battery, boolean powered) {
        Item(UUID id, int type, int charge, int condition, int orientation) {
            this(id, type, charge, condition, orientation, null, false);
        }

        Item radio(Item cell, boolean on) {
            return new Item(id, type, charge, condition, orientation, cell, on);
        }


        static Item fresh(int type) {
            return new Item(UUID.randomUUID(), type, TYPES[type].capacity(), 100, 0);
        }
    }

    private Item[] slots = new Item[SIZE];

    /** Detached single cell, consumed by the same ledger transfer as a field pickup. */
    public static PhysicalKit spareCell() {
        var pickup = new PhysicalKit();
        pickup.slots[RIGHT] = Item.fresh(CELL);
        return pickup;
    }

    public static PhysicalKit spentCell() {
        var kit = spareCell();
        kit.slots[RIGHT] = new Item(kit.id(RIGHT), CELL, 0, 100, 0);
        return kit;
    }

    /** Only exposed cells can feed the lamp, a relay socket or a drawer deposit. */
    public int bestCell() {
        int best = -1;
        for (int i = RIGHT; i < CARGO; i++) {
            if (type(i) == CELL && (best < 0 || slots[i].charge() > slots[best].charge())) best = i;
        }
        return best;
    }

    public int cellCharge() {
        int slot = bestCell();
        return slot < 0 ? -1 : slots[slot].charge();
    }

    public boolean dischargeCell() {
        int index = bestCell();
        if (index < 0 || slots[index].charge() == 0) return false;
        var item = slots[index];
        slots[index] = new Item(item.id(), CELL, item.charge() - 1, item.condition(), item.orientation());
        return true;
    }

    public boolean replaceLightCell() {
        int index = bestCell();
        int light = find(FLASHLIGHT);
        if (index < 0 || light < 0 || slots[light].charge() > 160
                || slots[index].charge() <= slots[light].charge()) return false;
        var old = slots[light];
        slots[light] = new Item(old.id(), FLASHLIGHT, slots[index].charge(), old.condition(), old.orientation());
        slots[index] = null;
        return true;
    }

    public static PhysicalKit migrate(int selected, int charge, int spares, int aid) {
        var kit = new PhysicalKit();
        kit.slots[RIGHT] = Item.fresh(FLASHLIGHT);
        kit.slots[SHOULDER] = Item.fresh(CAMERA);
        if (!kit.supplies(charge, spares, aid)) throw new IllegalArgumentException("Invalid legacy supply counts");
        if (selected == CAMERA || selected == DRESSING && aid > 0) kit.select(selected);
        return kit;
    }

    public int type(int slot) {
        return id(slot) == null ? -1 : slots[slot].type();
    }

    public UUID id(int slot) {
        return slot < 0 || slot >= SIZE || slots[slot] == null ? null : slots[slot].id();
    }

    public int find(int type) {
        if (type >= 0) {
            for (int i = 0; i < SIZE; i++) if (type(i) == type) return i;
        }
        return -1;
    }

    private int count(int type) {
        int total = 0;
        for (int slot = RIGHT; slot < CARGO; slot++) if (type(slot) == type) total++;
        return total;
    }

    public int charge() {
        int light = find(FLASHLIGHT);
        return light < 0 ? 0 : slots[light].charge();
    }

    public int cameraCharge() {
        int camera = find(CAMERA);
        return camera < 0 ? 0 : slots[camera].charge();
    }

    public void cameraCharge(int seconds) {
        if (seconds < 0 || seconds > TYPES[CAMERA].capacity()) throw new IllegalArgumentException("Camera charge");
        int camera = find(CAMERA);
        if (camera >= 0 && camera < CARGO && slots[camera].charge() != seconds) {
            var old = slots[camera];
            slots[camera] = new Item(old.id(), CAMERA, seconds, old.condition(), old.orientation());
        }
    }

    public int spares() { return count(CELL); }
    public int aid() { return count(DRESSING); }

    public void startPack() {
        if (slots[BACK] == null) slots[BACK] = Item.fresh(PACK);
    }

    /** Development stock. Never overwrite cargo or issue installed batteries. */
    public boolean stockRadios() {
        if (type(BACK) != PACK || slots[8] != null || slots[9] != null) return false;
        slots[8] = Item.fresh(RADIO);
        slots[9] = Item.fresh(RADIO);
        return true;
    }

    public UUID installedCell(int slot) {
        var radio = slots[slot];
        return radio == null || radio.battery() == null ? null : radio.battery().id();
    }

    public int radioSeconds(int slot) {
        return installedCell(slot) == null ? 0 : slots[slot].battery().charge();
    }

    public boolean radioOn(int slot) {
        return type(slot) == RADIO && slots[slot].powered();
    }

    public int receiver() {
        for (int slot = RIGHT; slot <= RIGHT_BELT; slot++) if (radioOn(slot)) return slot;
        return -1;
    }

    public boolean switchRadio() {
        if (type(RIGHT) != RADIO || radioSeconds(RIGHT) == 0) return false;
        var radio = slots[RIGHT];
        slots[RIGHT] = radio.radio(radio.battery(), !radio.powered());
        return true;
    }

    public boolean exchangeRadioCell() {
        if (type(RIGHT) != RADIO || radioOn(RIGHT) || (type(LEFT) != CELL && slots[LEFT] != null)) return false;
        var radio = slots[RIGHT];
        if (slots[LEFT] == null && (radio.battery() == null || spares() >= TYPES[CELL].maximum())) return false;
        slots[RIGHT] = radio.radio(slots[LEFT], false);
        slots[LEFT] = radio.battery();
        return true;
    }

    /** Powered radios draw current even inside a pack or on the ground. */
    public boolean drainRadios() {
        boolean changed = false;
        for (int i = 0; i < SIZE; i++) {
            if (!radioOn(i)) continue;
            var radio = slots[i];
            var old = radio.battery();
            int seconds = old.charge() - 1;
            var cell = new Item(old.id(), CELL, seconds, old.condition(), old.orientation());
            slots[i] = radio.radio(cell, seconds > 0);
            changed = true;
        }
        return changed;
    }

    private boolean fits(Item item, int slot) {
        if (slot < 0 || slot >= SIZE) return false;
        return fits(item == null ? -1 : item.type(), slot, slots[BACK] != null);
    }

    private static boolean fits(int type, int slot, boolean pack) {
        if (type == -1) return true;
        if (type < 0 || type >= TYPES.length) return false;
        return slot >= CARGO ? type != PACK && pack : TYPES[type].fits(slot);
    }

    /** Validate at a deserialization boundary before exposing a carried kit to gameplay. */
    public boolean valid() {
        if (slots == null || slots.length != SIZE) return false;
        var ids = new HashSet<UUID>();
        int[] totals = new int[TYPES.length];
        for (int i = 0; i < SIZE; i++) {
            var item = slots[i];
            if (item == null) continue;
            var cell = item.battery();
            if (cell != null && (item.type() != RADIO || cell.type() != CELL || cell.battery() != null
                    || cell.powered() || cell.id() == null || !ids.add(cell.id())
                    || cell.charge() < 0 || cell.charge() > TYPES[CELL].capacity()
                    || cell.condition() < 0 || cell.condition() > 100)) return false;
            if (item.powered() && (cell == null || cell.charge() == 0)) return false;
            int type = item.type();
            if (type < 0 || type >= TYPES.length || item.id() == null || !ids.add(item.id())
                    || !fits(item, i) || (i < CARGO && ++totals[type] > TYPES[type].maximum())
                    || item.charge() < 0 || item.charge() > TYPES[type].capacity()
                    || item.condition() < 0 || item.condition() > 100) return false;
        }
        return true;
    }

    /** Predict a destination from the owner's synchronized view. The ledger rechecks on release. */
    public static boolean canMove(int[] slots, int from, int to) {
        return slots.length == SIZE && canMove(slot -> slots[slot], from, to);
    }

    public boolean canMove(int from, int to) {
        return canMove(this::type, from, to);
    }

    private static boolean canMove(IntUnaryOperator types, int from, int to) {
        if (from < 0 || from >= SIZE || to < 0 || to >= SIZE || from == to) return false;
        int source = types.applyAsInt(from);
        int destination = types.applyAsInt(to);
        boolean pack = types.applyAsInt(BACK) == PACK;
        if (source < 0 || !fits(source, to, pack) || !fits(destination, from, pack)) return false;
        if ((from < CARGO) == (to < CARGO) || destination == source) return true;
        int incoming = from >= CARGO ? source : destination;
        if (incoming < 0) return true;
        int count = 0;
        for (int slot = 0; slot < CARGO; slot++) {
            if (types.applyAsInt(slot) == incoming) count++;
        }
        return count < TYPES[incoming].maximum();
    }

    public boolean move(int from, int to) {
        if (!canMove(from, to)) return false;
        var moving = slots[from];
        slots[from] = slots[to];
        slots[to] = moving;
        return true;
    }

    private int vacancy(Item item, boolean handsAllowed, boolean incoming) {
        for (int slot : PLACEMENT) {
            if (incoming && slot < CARGO && count(item.type()) >= TYPES[item.type()].maximum()) continue;
            if ((handsAllowed || slot >= LEFT_BELT) && slots[slot] == null && fits(item, slot)) return slot;
        }
        return -1;
    }

    /** A delayed wheel event must not pull equipment out of storage after a Carry move. */
    public boolean cycleTo(int type) {
        int held = type(RIGHT);
        return (held == FLASHLIGHT || held == CAMERA || held == DRESSING) && select(type);
    }

    public boolean select(int type) {
        int from = find(type);
        if (from < 0 || from >= CARGO || !fits(slots[from], RIGHT)) return false;
        if (from == RIGHT || move(from, RIGHT)) return true;
        // A consumable can occupy a belt that cannot take a camera.
        // Find another location for the displaced hand item first.
        int free = vacancy(slots[RIGHT], true, false);
        if (free < 0) {
            // At maximum legacy load the camera can be returned to the shoulder
            // if the slung flashlight takes the belt position being vacated.
            for (int other = SHOULDER; other >= LEFT; other--) {
                if (other != from && fits(slots[RIGHT], other) && fits(slots[other], from)) {
                    var selected = slots[from];
                    slots[from] = slots[other];
                    slots[other] = slots[RIGHT];
                    slots[RIGHT] = selected;
                    return true;
                }
            }
            return false;
        }
        slots[free] = slots[RIGHT];
        slots[RIGHT] = slots[from];
        slots[from] = null;
        return true;
    }

    private boolean stow(int hand) {
        return slots[hand] == null || move(hand, vacancy(slots[hand], false, false));
    }

    public boolean require(Hands requirement, int compatibleType, boolean autoStow) {
        if (requirement == null) return false;
        if (requirement == Hands.HELD) return compatibleType >= 0
                && (type(RIGHT) == compatibleType || type(LEFT) == compatibleType);
        if (requirement == Hands.NONE) return true;
        if (requirement == Hands.ONE) return slots[RIGHT] == null || slots[LEFT] == null
                || autoStow && (stow(RIGHT) || stow(LEFT));
        if (requirement == Hands.LEFT) return slots[LEFT] == null || autoStow && stow(LEFT);
        if (requirement == Hands.RIGHT) return slots[RIGHT] == null || autoStow && stow(RIGHT);
        if (slots[RIGHT] == null && slots[LEFT] == null) return true;
        if (!autoStow) return false;
        var original = slots.clone();
        if (stow(RIGHT) && stow(LEFT)) return true;
        slots = original;
        return false;
    }

    /** Atomic reconciliation of trusted drain, replacement, treatment and cache events. */
    public boolean supplies(int charge, int spares, int aid) {
        if (charge < 0 || charge > TYPES[FLASHLIGHT].capacity()
                || spares < 0 || spares > TYPES[CELL].maximum()
                || aid < 0 || aid > TYPES[DRESSING].maximum()) return false;
        int light = find(FLASHLIGHT);
        if (light < 0 && charge != 0) return false;
        if (spares != spares() || aid != aid()) {
            var original = slots.clone();
            while (spares() > spares) slots[find(CELL)] = null;
            if (aid() > aid) slots[find(DRESSING)] = null;
            while (spares() < spares || aid() < aid) {
                var added = Item.fresh(aid() < aid ? DRESSING : CELL);
                int target = -1;
                for (int slot : PLACEMENT) {
                    if (slot < CARGO && slots[slot] == null && fits(added, slot)) {
                        target = slot;
                        break;
                    }
                }
                if (target < 0) {
                    slots = original;
                    return false;
                }
                slots[target] = added;
            }
        }
        if (light >= 0 && light < CARGO && charge != charge()) {
            var old = slots[light];
            slots[light] = new Item(old.id(), FLASHLIGHT, charge, old.condition(), old.orientation());
        }
        return true;
    }

    /** Direct handoff never stows an item in a belt or closed pack. */
    public boolean handTo(UUID expected, PhysicalKit recipient) {
        if (expected == null || !expected.equals(id(RIGHT)) || recipient == null
                || recipient == this || recipient.slots[RIGHT] != null) return false;
        recipient.slots[RIGHT] = slots[RIGHT];
        if (!recipient.valid()) {
            recipient.slots[RIGHT] = null;
            return false;
        }
        slots[RIGHT] = null;
        return true;
    }

    public boolean transferTo(int slot, PhysicalKit recipient) {
        if (recipient == null || recipient == this || id(slot) == null) return false;
        var previous = slots.clone();
        if (recipient.receive(extract(slot))) return true;
        slots = previous;
        return false;
    }

    public boolean canStock(Flashlight light) {
        var candidate = new PhysicalKit();
        candidate.slots = slots.clone();
        return candidate.supplies(light.charge(), light.spares(), light.aid());
    }

    public PhysicalKit extract(int slot) {
        if (id(slot) == null) return null;
        var drop = new PhysicalKit();
        int end = slot == BACK ? SIZE : slot + 1;
        System.arraycopy(slots, slot, drop.slots, slot >= CARGO ? RIGHT : slot, end - slot);
        Arrays.fill(slots, slot, end, null);
        return drop;
    }

    /** Successful acquisition consumes the detached ledger so a second claimant fails. */
    public boolean receive(PhysicalKit drop) {
        if (drop == null || drop == this) return false;
        var candidate = new PhysicalKit();
        candidate.slots = slots.clone();
        if (drop.slots[BACK] != null) {
            if (slots[BACK] != null) return false;
            for (int i = RIGHT; i < BACK; i++) if (drop.slots[i] != null) return false;
            System.arraycopy(drop.slots, BACK, candidate.slots, BACK, SIZE - BACK);
        } else {
            Item pickup = null;
            for (var item : drop.slots) {
                if (item == null) continue;
                if (pickup != null) return false;
                pickup = item;
            }
            if (pickup == null) return false;
            int target = candidate.vacancy(pickup, true, true);
            if (target < 0) return false;
            candidate.slots[target] = pickup;
        }
        if (!candidate.valid()) return false;
        slots = candidate.slots;
        Arrays.fill(drop.slots, null);
        return true;
    }
}
