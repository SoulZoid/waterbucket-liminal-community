package dev.waterbucket.liminal.test.office;

import dev.waterbucket.liminal.server.LiminalServer;
import java.util.concurrent.ThreadLocalRandom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LiminalServer.class)
abstract class FixedOfficeSeedMixin {
    @Redirect(method = "join", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/ThreadLocalRandom;nextLong()J"))
    private long liminal$officeBenchmarkSeed(ThreadLocalRandom random) {
        Long tourSeed = Long.getLong("waterbucket_liminal.commercial_office_seed");
        if (tourSeed != null) return tourSeed;
        return Boolean.getBoolean("waterbucket_liminal.flashlight_furniture_benchmark") ? 719 : random.nextLong();
    }
}
