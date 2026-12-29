package dev.waterbucket.liminal.audio;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

public final class LiminalSounds {
    public static final SoundEvent AIR_HANDLER = event("air_handler");
    public static final SoundEvent DEPARTURE = event("departure");
    public static final SoundEvent EXPOSURE = event("exposure");
    public static final SoundEvent DUCT_KNOCK = event("duct_knock");
    public static final SoundEvent RELAY_CLICK = event("relay_click");

    public static final SoundEvent FREIGHT_START = event("freight_start");
    public static final SoundEvent FREIGHT_STOP = event("freight_stop");

    private static final java.util.List<String> OFFICE = java.util.List.of(
            "office_ring", "paper_feed", "upper_floor", "compressor", "key_return", "terminal_chime", "pressure_loss");

    public static SoundEvent office(String path) {
        return BuiltInRegistries.SOUND_EVENT.getValue(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", path));
    }

    private LiminalSounds() {}

    public static void register() {
        for (String path : OFFICE) {
            var clip = event(path);
            Registry.register(BuiltInRegistries.SOUND_EVENT, clip.location(), clip);
        }
        Registry.register(BuiltInRegistries.SOUND_EVENT, AIR_HANDLER.location(), AIR_HANDLER);
        Registry.register(BuiltInRegistries.SOUND_EVENT, DEPARTURE.location(), DEPARTURE);
        Registry.register(BuiltInRegistries.SOUND_EVENT, EXPOSURE.location(), EXPOSURE);
        Registry.register(BuiltInRegistries.SOUND_EVENT, DUCT_KNOCK.location(), DUCT_KNOCK);
        Registry.register(BuiltInRegistries.SOUND_EVENT, RELAY_CLICK.location(), RELAY_CLICK);
        Registry.register(BuiltInRegistries.SOUND_EVENT, FREIGHT_START.location(), FREIGHT_START);
        Registry.register(BuiltInRegistries.SOUND_EVENT, FREIGHT_STOP.location(), FREIGHT_STOP);
    }

    private static SoundEvent event(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", path));
    }
}
