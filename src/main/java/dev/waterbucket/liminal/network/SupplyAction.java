package dev.waterbucket.liminal.network;

import dev.waterbucket.liminal.interaction.FieldTarget;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SupplyAction(Mode mode, FieldTarget.Key target) implements CustomPacketPayload {
    public static final Type<SupplyAction> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "field_action_v2"));
    public enum Mode { PRIMARY_PRESS, MAINTENANCE, PRIMARY_RELEASE, EQUIP_LIGHT, EQUIP_CAMERA, EQUIP_DRESSING, NEXT, PREVIOUS, CAMERA_MODE }

    public SupplyAction(Mode mode) {
        this(mode, null);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, SupplyAction> CODEC = StreamCodec.of(
            (buffer, action) -> {
                buffer.writeEnum(action.mode());
                if (action.mode() == Mode.PRIMARY_PRESS) {
                    buffer.writeBoolean(action.target() != null);
                    if (action.target() != null) {
                        buffer.writeEnum(action.target().kind());
                        buffer.writeLong(action.target().location());
                    }
                }
            },
            buffer -> {
                Mode mode = buffer.readEnum(Mode.class);
                var target = mode == Mode.PRIMARY_PRESS && buffer.readBoolean()
                        ? new FieldTarget.Key(buffer.readEnum(FieldTarget.Kind.class), buffer.readLong()) : null;
                return new SupplyAction(mode, target);
            });

    public static void register() {
        PayloadTypeRegistry.playC2S().register(TYPE, CODEC);
    }

    @Override
    public Type<SupplyAction> type() { return TYPE; }
}
