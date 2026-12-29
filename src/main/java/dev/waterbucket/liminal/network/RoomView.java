package dev.waterbucket.liminal.network;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Architect;
import net.minecraft.core.BlockPos;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.NativeRoom;
import dev.waterbucket.liminal.generation.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Immutable architecture for one painted floor in one expedition pocket. */
public record RoomView(int originX, int originZ, Theme theme, int depth, List<NativeRoom> rooms,
                       List<FloorPlan.Passage> passages, UUID expedition, long seed, int geometry, BlockPos cache) implements CustomPacketPayload {
    private static final int MAX_ROOMS = 256;
    public static final RoomView EMPTY = new RoomView(0, 0, Theme.OFFICE, 0, List.of(), List.of(), new UUID(0, 0), 0L, 0, null);
    public static final Type<RoomView> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "native_floor_v4"));
    static final StreamCodec<RegistryFriendlyByteBuf, RoomView> CODEC =
            StreamCodec.of(RoomView::encode, RoomView::decode);

    public RoomView {
        rooms = List.copyOf(rooms);
        passages = List.copyOf(passages);
    }

    public static RoomView of(int originX, int originZ, FloorPlan floor, UUID expedition, long seed, int geometry) {
        return new RoomView(originX, originZ, floor.theme(), floor.depth(),
                floor.rooms().stream().map(room -> NativeRoom.from(floor, room)).toList(), floor.passages(), expedition, seed, geometry, cacheAt(originX, originZ, floor));
    }

    public static long cacheSeed(FloorPlan floor) {
        return floor.seed() ^ (0xD1B54A32D192ED03L * floor.depth());
    }

    public static BlockPos cacheAt(int originX, int originZ, FloorPlan floor) {
        if (floor.depth() <= 0) return null;
        int index = Math.floorMod(cacheSeed(floor), floor.rooms().size());
        if (index == floor.entry() || index == floor.exit()) return null;
        var room = floor.rooms().get(index);
        return new BlockPos(originX + room.x(), Pocket.BASE_Y, originZ + room.z());
    }

    public boolean contains(double x, double z) {
        return !rooms.isEmpty() && x >= originX && x < originX + Architect.X_SIZE
                && z >= originZ && z < originZ + Architect.Z_SIZE;
    }

    private static void encode(RegistryFriendlyByteBuf buf, RoomView view) {
        buf.writeBoolean(!view.rooms.isEmpty());
        if (view.rooms.isEmpty()) return;
        buf.writeVarInt(view.originX);
        buf.writeVarInt(view.originZ);
        buf.writeEnum(view.theme);
        buf.writeVarInt(view.depth);
        buf.writeUUID(view.expedition);
        buf.writeLong(view.seed);
        buf.writeVarInt(view.geometry);
        buf.writeBoolean(view.cache != null);
        if (view.cache != null) buf.writeBlockPos(view.cache);
        buf.writeVarInt(view.rooms.size());
        for (var room : view.rooms) {
            buf.writeVarInt(room.x());
            buf.writeVarInt(room.z());
            buf.writeVarInt(room.width());
            buf.writeVarInt(room.length());
            buf.writeVarInt(room.height());
            buf.writeEnum(room.family());
            buf.writeVarInt(room.detail());
            buf.writeVarInt(room.doors());
            buf.writeBoolean(room.markerRoom());
        }
        buf.writeVarInt(view.passages.size());
        for (var passage : view.passages) {
            buf.writeVarInt(passage.a());
            buf.writeVarInt(passage.b());
            buf.writeVarInt(passage.bend());
            buf.writeVarInt(passage.width());
        }
    }

    private static RoomView decode(RegistryFriendlyByteBuf buf) {
        if (!buf.readBoolean()) return EMPTY;
        int x = buf.readVarInt(), z = buf.readVarInt();
        Theme theme = buf.readEnum(Theme.class);
        int depth = buf.readVarInt();
        UUID expedition = buf.readUUID();
        long seed = buf.readLong();
        int geometry = buf.readVarInt();
        BlockPos cache = buf.readBoolean() ? buf.readBlockPos() : null;
        int roomCount = buf.readVarInt();
        if (roomCount < 1 || roomCount > MAX_ROOMS) throw new IllegalArgumentException("Invalid room count");
        var rooms = new ArrayList<NativeRoom>(roomCount);
        for (int i = 0; i < roomCount; i++) {
            rooms.add(new NativeRoom(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readEnum(NativeRoom.Family.class), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
        }
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ROOMS * 4) throw new IllegalArgumentException("Invalid passage count");
        var passages = new ArrayList<FloorPlan.Passage>(count);
        for (int i = 0; i < count; i++) {
            int a = buf.readVarInt(), b = buf.readVarInt(), bend = buf.readVarInt(), width = buf.readVarInt();
            if (a < 0 || b <= a || b >= roomCount || bend < 0 || bend >= Architect.X_SIZE || width < 1 || width > (geometry >= dev.waterbucket.liminal.generation.OfficeArchitecture.BASE_VERSION ? 7 : 5)) {
                throw new IllegalArgumentException("Invalid floor passage");
            }
            passages.add(new FloorPlan.Passage(a, b, bend, width));
        }
        return new RoomView(x, z, theme, depth, rooms, passages, expedition, seed, geometry, cache);
    }

    public static void register() { PayloadTypeRegistry.playS2C().register(TYPE, CODEC); }

    @Override public Type<RoomView> type() { return TYPE; }
}
