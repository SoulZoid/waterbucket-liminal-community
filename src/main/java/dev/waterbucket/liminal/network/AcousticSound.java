package dev.waterbucket.liminal.network;

import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** A server-mixed positional cue for one listener. No client-to-server counterpart. */
public record AcousticSound(UUID expedition, int depth, int emitter, ResourceLocation sound, SoundSource source,
                            Vec3 arrival, float gain, float pitch, float brightness, float reflection,
                            float decay, int reflectionDelay, long seed) implements CustomPacketPayload {
    public static final Type<AcousticSound> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "acoustic_sound"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AcousticSound> CODEC = StreamCodec.of((buffer, value) -> {
        buffer.writeUUID(value.expedition);
        buffer.writeVarInt(value.depth);
        buffer.writeVarInt(value.emitter);
        buffer.writeResourceLocation(value.sound);
        buffer.writeEnum(value.source);
        buffer.writeFloat((float) value.arrival.x);
        buffer.writeFloat((float) value.arrival.y);
        buffer.writeFloat((float) value.arrival.z);
        buffer.writeFloat(value.gain);
        buffer.writeFloat(value.pitch);
        buffer.writeFloat(value.brightness);
        buffer.writeFloat(value.reflection);
        buffer.writeFloat(value.decay);
        buffer.writeVarInt(value.reflectionDelay);
        buffer.writeLong(value.seed);
    }, buffer -> new AcousticSound(buffer.readUUID(), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readResourceLocation(), buffer.readEnum(SoundSource.class),
            new Vec3(buffer.readFloat(), buffer.readFloat(), buffer.readFloat()),
            buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
            buffer.readFloat(), buffer.readVarInt(), buffer.readLong()));

    public static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    @Override public Type<AcousticSound> type() { return TYPE; }
}
