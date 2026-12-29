package dev.waterbucket.liminal.test.office;

import dev.waterbucket.liminal.generation.OfficeArchitecture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Select the previous shell only for fresh diagnostic worlds. Never change restored footprints. */
@Mixin(targets = "dev.waterbucket.liminal.server.ExpeditionStore$Footprint")
abstract class ReviewFootprintMixin {
    @ModifyConstant(method = "of(Ldev/waterbucket/liminal/expedition/Expeditions$Run;"
            + "Ldev/waterbucket/liminal/corruption/Corruption;Ldev/waterbucket/liminal/anomaly/AnomalyPolicy;Z)"
            + "Ldev/waterbucket/liminal/server/ExpeditionStore$Footprint;",
            require = 0, remap = false, constant = @Constant(intValue = OfficeArchitecture.VERSION))
    private static int liminal$reviewRevision(int current) {
        return Boolean.getBoolean("waterbucket_liminal.review_rooms")
                && "stores".equals(System.getProperty("waterbucket_liminal.review_family"))
                ? OfficeArchitecture.ELECTRICAL_VERSION : current;
    }
}
