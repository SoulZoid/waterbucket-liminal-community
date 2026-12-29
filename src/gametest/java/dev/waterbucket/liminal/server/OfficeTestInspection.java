package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.test.office.OfficePowerAccessor;
import java.util.Map;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.Surface;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.server.MinecraftServer;

public final class OfficeTestInspection {
    private OfficeTestInspection() {}

    public static FloorPlan floor(MinecraftServer server) {
        var runtime = LiminalServer.get();
        var run = runtime.run(server.getPlayerList().getPlayers().getFirst());
        return runtime.floor(run);
    }

    public static void darken(MinecraftServer server) {
        var player = server.getPlayerList().getPlayers().getFirst();
        var runtime = LiminalServer.get();
        var run = runtime.run(player);
        @SuppressWarnings("unchecked")
        var footprints = (Map<Pocket, ExpeditionStore.Footprint>) ((OfficePowerAccessor) (Object) runtime).liminal$footprints();
        var old = footprints.get(run.pocket());
        footprints.put(run.pocket(), new ExpeditionStore.Footprint(old.pocket(), old.seed(), old.depth(),
                old.forcedCorruption(), old.forcedAnomaly(), old.policy(), old.anomalies(), old.geometryVersion()));
        var level = player.serverLevel();
        for (var voxel : Blueprint.of(runtime.floor(run)).occupied()) {
            var pos = new BlockPos(old.pocket().x() + voxel.x(),
                    Pocket.BASE_Y + voxel.y(), old.pocket().z() + voxel.z());
            var state = level.getBlockState(pos);
            if (state.is(LiminalBlocks.state(Surface.OFFICE_FIXTURE).getBlock())) {
                level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, false));
            } else if (state.getLightEmission() > 0) {
                level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
        }
    }
}
