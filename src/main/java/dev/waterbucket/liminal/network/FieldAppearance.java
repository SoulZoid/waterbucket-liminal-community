package dev.waterbucket.liminal.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Equipment appearance for another expedition player. A slot of -1 clears the appearance. */
public record FieldAppearance(int entityId, int visibleSlot) implements CustomPacketPayload {
    public static final Type<FieldAppearance> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "field_appearance"));
    private static final StreamCodec<RegistryFriendlyByteBuf, FieldAppearance> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FieldAppearance::entityId,
            ByteBufCodecs.VAR_INT, FieldAppearance::visibleSlot,
            FieldAppearance::new);

    public static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    @Override public Type<FieldAppearance> type() { return TYPE; }
}
