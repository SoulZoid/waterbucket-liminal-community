package dev.waterbucket.liminal.client.audio;

import java.util.HashMap;
import java.util.Map;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/** Decay buckets share a small set of reverb slots per OpenAL context. */
public final class AcousticEffects {
    private static final float[] DECAYS = {.24f, .48f, .85f, 1.4f, 2.3f, 3.8f};
    private static final Map<Long, int[]> slots = new HashMap<>();

    private AcousticEffects() {}

    public static long supportedContext() {
        if (Boolean.getBoolean("waterbucket_liminal.disable_efx")) return 0;
        long context = ALC10.alcGetCurrentContext();
        return context != 0 && ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(context), "ALC_EXT_EFX")
                ? context : 0;
    }

    public static synchronized void reverb(long context, int source, float decay) {
        if (ALC10.alcGetInteger(ALC10.alcGetContextsDevice(context), EXTEfx.ALC_MAX_AUXILIARY_SENDS) == 0) return;
        int bucket = 0;
        while (bucket + 1 < DECAYS.length && decay > (DECAYS[bucket] + DECAYS[bucket + 1]) / 2) bucket++;
        int[] byDecay = slots.computeIfAbsent(context, ignored -> new int[DECAYS.length]);
        if (byDecay[bucket] == 0) byDecay[bucket] = createSlot(bucket);
        if (byDecay[bucket] > 0) {
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, byDecay[bucket], 0, EXTEfx.AL_FILTER_NULL);
        }
    }

    private static int createSlot(int bucket) {
        int effect = EXTEfx.alGenEffects();
        if (effect == 0) return -1;
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, DECAYS[bucket]);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, .11f + bucket * .029f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, .43f + bucket * .075f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_DELAY, .014f + bucket * .008f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, .55f + bucket * .11f);
        int slot = EXTEfx.alGenAuxiliaryEffectSlots();
        if (slot != 0) EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
        EXTEfx.alDeleteEffects(effect);
        if (AL10.alGetError() == AL10.AL_NO_ERROR && slot != 0) return slot;
        if (slot != 0) EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
        return -1;
    }

    /** Called after the sound engine has released its sources, before context destruction. */
    public static synchronized void release(long context) {
        int[] cached = slots.remove(context);
        if (cached == null || ALC10.alcGetCurrentContext() != context) return;
        for (int slot : cached) {
            if (slot > 0) EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
        }
    }
}
