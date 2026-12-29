package dev.waterbucket.liminal.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import dev.waterbucket.liminal.survival.CameraMode;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Read-only status for presentation. Progression and danger are calculated on the server. */
public record ExpeditionStatus(int depth, int exposure, boolean dead, boolean beam, int charge, int spares, int aid, boolean ballastFault, boolean mainsOffline, boolean liftArrival, int selectedSlot, CameraMode cameraMode, int cameraCharge, boolean cacheClaimed, boolean cameraRaised) implements CustomPacketPayload {
    public static final ExpeditionStatus WAITING = new ExpeditionStatus(-1, 0, false, false, 0, 0, 0, false, false, false, 0, CameraMode.STANDARD, 0, false, false);
    public static final Type<ExpeditionStatus> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "expedition_status_v8"));
    private static final StreamCodec<RegistryFriendlyByteBuf, ExpeditionStatus> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.depth());
                buf.writeVarInt(value.exposure());
                buf.writeBoolean(value.dead());
                buf.writeBoolean(value.beam());
                buf.writeVarInt(value.charge());
                buf.writeVarInt(value.spares());
                buf.writeVarInt(value.aid());
                buf.writeBoolean(value.ballastFault());
                buf.writeBoolean(value.mainsOffline());
                buf.writeBoolean(value.liftArrival());
                buf.writeVarInt(value.selectedSlot());
                buf.writeEnum(value.cameraMode());
                buf.writeVarInt(value.cameraCharge());
                buf.writeBoolean(value.cacheClaimed());
                buf.writeBoolean(value.cameraRaised());
            }, buf -> new ExpeditionStatus(buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(),
                    buf.readEnum(CameraMode.class), buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));

    public static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    @Override
    public Type<ExpeditionStatus> type() { return TYPE; }
}
