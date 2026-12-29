package dev.waterbucket.liminal.test;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.dimension.LevelStem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GameTestServer.class)
abstract class GameTestDimensionsMixin {
    // Match the normal dedicated server's dimension bake. The flat test overworld
    // still comes from the GameTest preset.
    @ModifyVariable(method = "method_40377", at = @At("STORE"), ordinal = 0)
    private static Registry<LevelStem> liminal$includeDatapackDimensions(
            Registry<LevelStem> empty, LevelSettings settings, WorldLoader.DataLoadContext context) {
        return context.datapackDimensions().lookupOrThrow(Registries.LEVEL_STEM);
    }
}
