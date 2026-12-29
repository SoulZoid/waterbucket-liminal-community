package dev.waterbucket.liminal.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LiftRide(Phase phase, BlockPos gate, long departedAt, long brakeAt, boolean descending) implements CustomPacketPayload {
    public static final int LAMP_INTERVAL = 80;
    public static final int BRAKE_TICKS = 40;
    public static final int SETTLE_TICKS = 12;

    public enum Phase { DEPART, TRANSFER, BRAKE }

    public static final Type<LiftRide> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "shared_lift_ride"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LiftRide> CODEC = StreamCodec.of(
            (buf, ride) -> {
                buf.writeEnum(ride.phase());
                buf.writeBlockPos(ride.gate());
                buf.writeVarLong(ride.departedAt());
                buf.writeVarLong(ride.brakeAt());
                buf.writeBoolean(ride.descending());
            }, buf -> new LiftRide(buf.readEnum(Phase.class), buf.readBlockPos(),
                    buf.readVarLong(), buf.readVarLong(), buf.readBoolean()));

    public static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    @Override
    public Type<LiftRide> type() { return TYPE; }
}
