package dev.waterbucket.liminal.client.audio;

import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.network.AcousticSound;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Renders a listener-specific mix using Minecraft's OpenAL sound manager. */
public final class AcousticPlayback {
    private record Mix(Vec3 position, float gain, float brightness, long tick) {}
    private record Reflection(Cue cue, long tick) {}

    private final Map<Integer, Mix> emitters = new HashMap<>();
    private final ArrayDeque<Reflection> pending = new ArrayDeque<>();
    private final ArrayDeque<Cue> playing = new ArrayDeque<>();
    private UUID expedition;
    private int depth = -1;
    private int originX;
    private int originZ;
    private long tick;

    public void register() {
        ClientPlayNetworking.registerGlobalReceiver(AcousticSound.TYPE, (packet, context) ->
                receive(context.client(), packet));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private boolean synchronize(Minecraft client) {
        boolean active = client.level != null && client.player != null
                && client.level.dimension().equals(ComplexDimension.KEY)
                && Atmosphere.status().depth() >= 0;
        var view = FieldEquipment.floorView();
        UUID next = active ? view.expedition() : null;
        int nextDepth = active ? view.depth() : -1;
        if (!java.util.Objects.equals(next, expedition) || depth != nextDepth
                || (active && (originX != view.originX() || originZ != view.originZ()))) {
            pending.clear();
            emitters.clear();
            for (Cue cue : playing) client.getSoundManager().stop(cue);
            playing.clear();
            expedition = next;
            depth = nextDepth;
            originX = view.originX();
            originZ = view.originZ();
        }
        return active;
    }

    private void receive(Minecraft client, AcousticSound packet) {
        if (!synchronize(client) || !packet.expedition().equals(expedition) || packet.depth() != depth
                || !FieldEquipment.floorView().contains(packet.arrival().x, packet.arrival().z)
                || (packet.source() == SoundSource.AMBIENT && !Atmosphere.settings().roomTone())) return;

        Mix mix = new Mix(packet.arrival(), packet.gain(), packet.brightness(), tick);
        if (packet.emitter() >= 0) {
            Mix prior = emitters.get(packet.emitter());
            if (prior != null && tick - prior.tick < 12 && prior.position.distanceToSqr(mix.position) < 36) {
                mix = new Mix(prior.position.lerp(mix.position, .66),
                        prior.gain + (mix.gain - prior.gain) * .73f,
                        prior.brightness + (mix.brightness - prior.brightness) * .65f, tick);
            }
            emitters.put(packet.emitter(), mix);
        }
        play(client, new Cue(packet, mix.position, mix.gain, mix.brightness, packet.decay()));
        int delay = Math.max(1, Math.round(packet.reflectionDelay() / 50f));
        float reflection = mix.gain * packet.reflection();
        if (reflection < .018f || pending.size() >= 24) return;
        Vec3 mirror = client.player.position().lerp(mix.position, -.22);
        pending.addLast(new Reflection(new Cue(packet, mirror, reflection, mix.brightness * .65f, 0), tick + delay));
        float decayGain = reflection * Math.min(.66f, packet.decay() / 2.5f);
        if (decayGain > .022f && pending.size() < 24) {
            pending.addLast(new Reflection(new Cue(packet, mirror, decayGain, mix.brightness * .43f, 0), tick + delay + 2));
        }
    }

    private void tick(Minecraft client) {
        tick++;
        if (!synchronize(client)) return;
        if (tick % 20 == 0) {
            emitters.values().removeIf(mix -> tick - mix.tick >= 20);
            playing.removeIf(cue -> !client.getSoundManager().isActive(cue));
        }
        for (Iterator<Reflection> it = pending.iterator(); it.hasNext();) {
            Reflection reflection = it.next();
            if (tick < reflection.tick) continue;
            play(client, reflection.cue);
            it.remove();
        }
    }

    private void play(Minecraft client, Cue cue) {
        if (playing.size() >= 32) client.getSoundManager().stop(playing.removeFirst());
        playing.addLast(cue);
        client.getSoundManager().play(cue);
    }

    public static final class Cue extends AbstractSoundInstance {
        private final float brightness;
        private final float decay;

        Cue(AcousticSound sound, Vec3 position, float gain, float brightness, float decay) {
            super(SoundEvent.createVariableRangeEvent(sound.sound()), sound.source(), RandomSource.create(sound.seed()));
            this.brightness = Math.clamp(brightness, 0, 1);
            this.decay = Math.clamp(decay, 0, 4);
            x = position.x;
            y = position.y;
            z = position.z;
            volume = Math.clamp(gain, 0, 2);
            pitch = sound.pitch();
            attenuation = Attenuation.NONE; // The server already computed distance and barrier loss.
        }

        public float brightness() { return brightness; }
        public float decay() { return decay; }
    }
}
