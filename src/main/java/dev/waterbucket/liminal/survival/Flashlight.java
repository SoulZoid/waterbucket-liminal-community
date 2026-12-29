package dev.waterbucket.liminal.survival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Persistent supplies. The beam switch stays off on a new connection. */
public record Flashlight(int charge, int spares, int aid, String cacheExpedition, int cacheDepth) {
    private static final int CAPACITY = 480;
    private static final int MAX_SPARES = 2;
    private static final Flashlight NEW = new Flashlight(CAPACITY, 1, 0, "", -1);
    private static final Codec<Flashlight> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(0, CAPACITY).fieldOf("charge").forGetter(Flashlight::charge),
            Codec.intRange(0, MAX_SPARES).fieldOf("spares").forGetter(Flashlight::spares),
            Codec.intRange(0, 1).optionalFieldOf("aid", 0).forGetter(Flashlight::aid),
            Codec.STRING.fieldOf("cache_expedition").forGetter(Flashlight::cacheExpedition),
            Codec.INT.fieldOf("cache_depth").forGetter(Flashlight::cacheDepth)
    ).apply(instance, Flashlight::new));
    private static AttachmentType<Flashlight> attachment;

    public static void register() {
        attachment = AttachmentRegistry.createPersistent(
                ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "flashlight"), CODEC);
    }

    public static Flashlight read(ServerPlayer player) {
        return player.getAttachedOrElse(attachment, NEW);
    }

    public void save(ServerPlayer player) {
        player.setAttached(attachment, this);
    }

    public int percent() {
        return (charge * 100 + CAPACITY - 1) / CAPACITY;
    }

    public Flashlight drain() {
        return charge == 0 ? this : new Flashlight(charge - 1, spares, aid, cacheExpedition, cacheDepth);
    }

    public Flashlight replace() {
        return spares == 0 || charge > CAPACITY / 3 ? this
                : new Flashlight(CAPACITY, spares - 1, aid, cacheExpedition, cacheDepth);
    }

    public Flashlight useAid() {
        return aid == 0 ? this : new Flashlight(charge, spares, aid - 1, cacheExpedition, cacheDepth);
    }

    public Flashlight receiveSpare() {
        return spares == MAX_SPARES ? this : new Flashlight(charge, spares + 1, aid, cacheExpedition, cacheDepth);
    }

    public Flashlight receiveAid() {
        return aid == 1 ? this : new Flashlight(charge, spares, 1, cacheExpedition, cacheDepth);
    }

    public boolean claimed(UUID expedition, int depth) {
        return expedition.toString().equals(cacheExpedition) && depth <= cacheDepth;
    }

    public Flashlight discover(UUID expedition, int depth, boolean medical) {
        if (claimed(expedition, depth) || (medical ? aid == 1 : spares == MAX_SPARES)) {
            return this;
        }
        return new Flashlight(charge, spares + (medical ? 0 : 1), aid + (medical ? 1 : 0), expedition.toString(), depth);
    }
}
