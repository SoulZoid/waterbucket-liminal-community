package dev.waterbucket.liminal.dimension;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Wall instruments and conduit. The server places a physical pose, clients receive a normal block update. */
public final class PlantBlocks {
    private record Part(String id, boolean control, double[][] boxes) {}
    private static final Map<String, Block> PARTS = new HashMap<>();
    private static final Set<Block> CONTROLS = new HashSet<>();

    private PlantBlocks() {}

    public static void register() {
        var stream = Objects.requireNonNull(PlantBlocks.class.getResourceAsStream(
                "/assets/waterbucket_liminal/plant_geometry.json"), "Missing plant geometry");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            for (var part : new Gson().fromJson(reader, Part[].class)) {
                var id = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "plant_" + part.id());
                var key = ResourceKey.create(Registries.BLOCK, id);
                var properties = BlockBehaviour.Properties.of().setId(key).strength(-1, 3600000)
                        .noLootTable().sound(SoundType.METAL);
                // The amber reserve lamp at the distribution panel remains available during a mains loss.
                if (part.id().equals("bus_feed")) properties.lightLevel(state -> 5);
                var block = new ArchitecturalBlock(properties, new ArchitecturalBlock.Geometry(true, part.boxes()));
                PARTS.put(part.id(), Registry.register(BuiltInRegistries.BLOCK, key, block));
                if (part.control()) CONTROLS.add(block);
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot read plant kit", error);
        }
    }

    /** Facing is the outward panel normal, horizontal run direction or first elbow port. */
    public static BlockState state(String id, Direction facing) {
        Block block = PARTS.get(id);
        if (block == null) throw new IllegalArgumentException("Unknown plant part " + id);
        return block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
    }

    public static boolean isControl(BlockState state) {
        return CONTROLS.contains(state.getBlock());
    }
}
