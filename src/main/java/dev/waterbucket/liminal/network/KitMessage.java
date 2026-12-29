package dev.waterbucket.liminal.network;

import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public final class KitMessage {
    private KitMessage() {}

    // Owner actions use the same revision and item identity as equipment moves.
    public static final int RADIO_CELL = -3, RADIO_POWER = -4, RADIO_PULSE = -5;

    public record Move(long revision, UUID item, int from, int to) implements CustomPacketPayload {
        public static final Type<Move> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "kit_move"));
        public Type<Move> type() { return TYPE; }
    }

    public record View(int entity, long revision, int[] slots, UUID[] ids) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "kit_view"));
        public Type<View> type() { return TYPE; }
    }

    /** A cosmetic timeline for a validated transfer. A zero duration clears it. */
    public record Handling(int entity, int from, int to, int itemType, int duration, int elapsed)
            implements CustomPacketPayload {
        public static final Type<Handling> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "kit_handling"));

        public Type<Handling> type() { return TYPE; }
    }

    /** Owner-only interruption, independent of health packet coalescing. */
    public record Hurt(int entity) implements CustomPacketPayload {
        public static final Type<Hurt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "kit_hurt"));
        public Type<Hurt> type() { return TYPE; }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Hurt.TYPE, StreamCodec.of(
                (buf, hurt) -> buf.writeVarInt(hurt.entity()), buf -> new Hurt(buf.readVarInt())));
        PayloadTypeRegistry.playC2S().register(Move.TYPE, StreamCodec.of((buf, move) -> {
            buf.writeLong(move.revision());
            buf.writeUUID(move.item());
            buf.writeByte(move.from());
            buf.writeByte(move.to());
        }, buf -> new Move(buf.readLong(), buf.readUUID(), buf.readByte(), buf.readByte())));
        PayloadTypeRegistry.playS2C().register(Handling.TYPE, StreamCodec.of((buf, action) -> {
            buf.writeVarInt(action.entity());
            buf.writeByte(action.from());
            buf.writeByte(action.to());
            buf.writeByte(action.itemType());
            buf.writeByte(action.duration());
            buf.writeByte(action.elapsed());
        }, buf -> new Handling(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readUnsignedByte(), buf.readUnsignedByte())));
        PayloadTypeRegistry.playS2C().register(View.TYPE, StreamCodec.of((buf, view) -> {
            buf.writeVarInt(view.entity());
            buf.writeLong(view.revision());
            buf.writeBoolean(view.ids() != null);
            for (int i = 0; i < view.slots().length; i++) {
                buf.writeByte(view.slots()[i]);
                if (view.ids() != null && view.slots()[i] >= 0) buf.writeUUID(view.ids()[i]);
            }
        }, KitMessage::read));
    }

    private static View read(RegistryFriendlyByteBuf buf) {
        int entity = buf.readVarInt();
        long revision = buf.readLong();
        UUID[] ids = buf.readBoolean() ? new UUID[10] : null;
        int[] slots = new int[ids == null ? 6 : 10];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = buf.readByte();
            if (ids != null && slots[i] >= 0) ids[i] = buf.readUUID();
        }
        return new View(entity, revision, slots, ids);
    }
}
