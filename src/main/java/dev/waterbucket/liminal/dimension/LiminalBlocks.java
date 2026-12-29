package dev.waterbucket.liminal.dimension;

import dev.waterbucket.liminal.generation.ArchitecturalProfiles;
import dev.waterbucket.liminal.generation.Facing;
import dev.waterbucket.liminal.generation.Surface;
import net.minecraft.core.Direction;
import java.util.EnumMap;
import java.util.Locale;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class LiminalBlocks {
    private static final EnumMap<Surface, BlockState> STATES = new EnumMap<>(Surface.class);

    private LiminalBlocks() {}

    public static void register() {
        STATES.put(Surface.AIR, Blocks.AIR.defaultBlockState());
        var geometry = ArchitecturalBlock.Geometry.read();
        for (Surface surface : Surface.values()) {
            if (surface == Surface.AIR) continue;
            if (surface == Surface.WATER) {
                STATES.put(surface, Blocks.WATER.defaultBlockState());
                continue;
            }
            if (surface == Surface.OFFICE_LIGHT_SOURCE) {
                STATES.put(surface, Blocks.LIGHT.defaultBlockState().setValue(
                        net.minecraft.world.level.block.LightBlock.LEVEL, 0));
                continue;
            }
            if (surface == Surface.OFFICE_DIRECTORY) {
                STATES.put(surface, Blocks.AIR.defaultBlockState());
                continue;
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", surface.name().toLowerCase(Locale.ROOT));
            var key = ResourceKey.create(Registries.BLOCK, id);
            int luminance = switch (surface) {
                case LIGHT, FLUORESCENT -> 15;
                case FLUORESCENT_COLD, INDUSTRIAL_FIXTURE -> 13;
                case HOTEL_SCONCE, LAMP_SHADE, STREET_HEAD -> 12;
                case EMERGENCY_LIGHT, EXIT_SIGN -> 7;
                case FLUORESCENT_FAULT -> 5;
                case LIGHT_DIM -> 4;
                case ARRIVAL, DEPARTURE -> 9;
                default -> 0;
            };
            SoundType sound = switch (surface) {
                case OFFICE_CARPET, HOTEL_CARPET, STAINED_CARPET, UPHOLSTERY -> SoundType.WOOL;
                case VENEER, TRUNK, HARDWOOD -> SoundType.WOOD;
                case LEAVES -> SoundType.GRASS;
                default -> SoundType.STONE;
            };
            var properties = BlockBehaviour.Properties.of().setId(key)
                    .strength(-1, 3_600_000).noLootTable().sound(sound).lightLevel(state -> luminance);
            var shape = geometry.get(switch (surface) {
                case OFFICE_CONTROL -> "wall_panel";
                case OFFICE_FIXTURE -> "fluorescent";
                default -> id.getPath();
            });
            var profile = ArchitecturalProfiles.collisionBoxes(surface);
            if (profile != null) shape = new ArchitecturalBlock.Geometry(true, profile);
            Block block;
            if (surface == Surface.OFFICE_FIXTURE) {
                properties.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 15 : 0);
                block = new CircuitFixtureBlock(properties, shape);
            } else if (surface == Surface.LIFT_CALL) {
                block = new CircuitFixtureBlock(properties, shape);
            } else if (surface == Surface.FLUORESCENT_FAULT) {
                properties.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 11 : luminance);
                block = new FaultFixtureBlock(properties, shape);
            } else {
                block = shape == null ? new Block(properties) : new ArchitecturalBlock(properties, shape);
            }
            STATES.put(surface, Registry.register(BuiltInRegistries.BLOCK, key, block).defaultBlockState());
        }
    }

    public static boolean isOfficeControl(BlockState state) {
        return state.is(STATES.get(Surface.OFFICE_CONTROL).getBlock())
                || state.is(STATES.get(Surface.LIFT_CALL).getBlock())
                || state.is(STATES.get(Surface.LIFT_PANEL).getBlock());
    }

    public static boolean hasDetailedModel(BlockState state) {
        return state.getBlock() instanceof ArchitecturalBlock
                || state.getBlock() instanceof dev.waterbucket.liminal.foundation.FurnitureBlock;
    }

    public static boolean isGlassPartition(BlockState state) {
        return state.is(STATES.get(Surface.GLASS_PARTITION).getBlock());
    }

    public static BlockState state(Surface surface) {
        return STATES.get(surface);
    }

    public static BlockState state(Surface surface, Facing facing) {
        BlockState state = state(surface);
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return state;
        Direction direction = switch (facing) {
            case NORTH -> Direction.NORTH;
            case EAST -> Direction.EAST;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
        };
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
    }
}
