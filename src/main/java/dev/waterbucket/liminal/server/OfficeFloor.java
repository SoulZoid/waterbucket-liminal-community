package dev.waterbucket.liminal.server;

import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.generation.Blueprint;
import dev.waterbucket.liminal.generation.OfficeArchitecture;
import dev.waterbucket.liminal.generation.FloorPlan;
import dev.waterbucket.liminal.generation.OfficeObjective;
import dev.waterbucket.liminal.generation.Surface;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import dev.waterbucket.liminal.audio.NoiseHistory;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class OfficeFloor {
    private final ServerLevel level;
    private final Pocket pocket;
    private final FloorPlan plan;
    private final OfficeObjective objective;

    OfficeFloor(ServerLevel level, Pocket pocket, FloorPlan plan) {
        this.level = level;
        this.pocket = pocket;
        this.plan = plan;
        objective = plan.objective();
    }

    OfficeObjective.Control controlAt(BlockPos position) {
        for (var control : OfficeObjective.Control.values()) {
            if (position.equals(world(objective.landingControl(plan, control)))) return control;
        }
        return null;
    }

    void restorePower() {
        for (var voxel : Blueprint.of(plan).occupied()) {
            if (voxel.surface() != Surface.OFFICE_FIXTURE && voxel.surface() != Surface.OFFICE_LIGHT_SOURCE) continue;
            var position = world(new OfficeObjective.Point(voxel.x(), voxel.y(), voxel.z()));
            var state = level.getBlockState(position);
            if (state.is(LiminalBlocks.state(voxel.surface()).getBlock())) {
                var lit = voxel.surface() == Surface.OFFICE_FIXTURE ? state.setValue(BlockStateProperties.LIT, true)
                        : state.setValue(net.minecraft.world.level.block.LightBlock.LEVEL,
                            OfficeArchitecture.mainsLevel(plan, voxel.x(), voxel.z()));
                level.setBlockAndUpdate(position, lit);
            }
        }
        LiminalServer.machinery(level, world(objective.control(plan, OfficeObjective.Control.BREAKER)),
                SoundEvents.LEVER_CLICK, NoiseHistory.Category.MACHINERY, 1.6f, .65f);
    }

    void installLiftControls() {
        for (var control : new OfficeObjective.Control[]{OfficeObjective.Control.CALL, OfficeObjective.Control.TRAVEL}) {
            var original = world(objective.control(plan, control));
            var landing = world(objective.landingControl(plan, control));
            if (!original.equals(landing)) {
                level.setBlockAndUpdate(original, LiminalBlocks.state(Surface.AIR));
                level.setBlockAndUpdate(landing, LiminalBlocks.state(control == OfficeObjective.Control.CALL
                        ? Surface.LIFT_CALL : Surface.LIFT_PANEL));
            }
        }
    }

    void callLit(boolean lit) {
        var pos = world(objective.landingControl(plan, OfficeObjective.Control.CALL));
        var state = level.getBlockState(pos);
        if (state.is(LiminalBlocks.state(Surface.LIFT_CALL).getBlock())) {
            level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, lit));
        }
    }

    void doors(int room, boolean open) {
        var gates = OfficeObjective.doors(plan.rooms().get(room));
        for (var gate : gates) {
            level.setBlockAndUpdate(world(gate), LiminalBlocks.state(open ? Surface.AIR : Surface.INDUSTRIAL_STEEL));
        }
        LiminalServer.machinery(level, world(gates.getFirst()), open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                NoiseHistory.Category.DOOR, 1.3f, .72f);
    }

    private BlockPos world(OfficeObjective.Point point) {
        return new BlockPos(pocket.x() + point.x(), Pocket.BASE_Y + point.y(), pocket.z() + point.z());
    }
}
