package dev.waterbucket.liminal.test.office;

import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.server.LiminalServer;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LiminalServer.class)
public interface OfficePowerAccessor {
    @Accessor("footprints")
    Map<Pocket, ?> liminal$footprints();
}
