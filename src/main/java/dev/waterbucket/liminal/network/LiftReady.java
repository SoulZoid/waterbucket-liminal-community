package dev.waterbucket.liminal.network;

import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A client has rendered the destination cabin for one particular departure. */
public record LiftReady(UUID expedition, int depth, long departedAt) implements CustomPacketPayload {
    public static final Type<LiftReady> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "lift_ready_v2"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LiftReady> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeUUID(value.expedition());
                buf.writeVarInt(value.depth());
                buf.writeVarLong(value.departedAt());
            }, buf -> new LiftReady(buf.readUUID(), buf.readVarInt(), buf.readVarLong()));

    public static void register() {
        PayloadTypeRegistry.playC2S().register(TYPE, CODEC);
    }

    @Override
    public Type<LiftReady> type() { return TYPE; }
}
