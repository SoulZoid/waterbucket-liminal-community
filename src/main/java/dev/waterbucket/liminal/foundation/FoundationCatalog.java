package dev.waterbucket.liminal.foundation;

import com.google.gson.Gson;
import dev.waterbucket.liminal.Liminal;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class FoundationCatalog {
    private static final Map<String, FurnitureBlock> BLOCKS = new LinkedHashMap<>();

    public record Point(String name, double[] point) {}
    public record Clearance(String name, double[] box) {}

    public record Asset(String id, double[] size, double[][] collision, double[][] occlusion,
                        Point[] anchors, Clearance[] clearance, String[] affordances, boolean sharedOnly) {
        public Asset {
            if (java.util.Arrays.deepEquals(collision, occlusion)) occlusion = collision;
        }

        public double x(int turn, double x, double z) {
            return switch (turn) {
                case 1 -> size[2] - z;
                case 2 -> size[0] - x;
                case 3 -> z;
                default -> x;
            };
        }

        public double z(int turn, double x, double z) {
            return switch (turn) {
                case 1 -> x;
                case 2 -> size[2] - z;
                case 3 -> size[0] - x;
                default -> z;
            };
        }

        int width(int turn, int fraction) {
            return cells(size[(turn & 1) == 0 ? 0 : 2] + fraction / 4.0);
        }

        int depth(int turn, int fraction) {
            return cells(size[(turn & 1) == 0 ? 2 : 0] + fraction / 4.0);
        }

        int height() {
            return cells(size[1]);
        }

        private static int cells(double value) {
            return Math.max(1, (int) Math.ceil(value - 1e-6));
        }
    }

    private FoundationCatalog() {}

    public static void register() {
        var stream = Objects.requireNonNull(Liminal.class.getResourceAsStream("/data/waterbucket_liminal/foundation/catalog.json"));
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            for (var asset : new Gson().fromJson(reader, Asset[].class)) register(asset);
            var cube = new double[][]{{0, 0, 0, 1, 1, 1}};
            for (String id : new String[]{"opening_infill", "lift_brushed_steel", "lift_leaf", "lift_indicator"}) {
                var shape = id.equals("lift_indicator") ? new double[0][] : cube;
                register(new Asset(id, new double[]{1, 1, 1}, shape, shape,
                        new Point[0], new Clearance[0], new String[0], true));
            }
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private static void register(Asset asset) {
        var key = ResourceKey.create(Registries.BLOCK, id("foundation_" + asset.id()));
        var properties = BlockBehaviour.Properties.of().setId(key).strength(1.5f).noLootTable()
                .noOcclusion().dynamicShape();
        var block = Registry.register(BuiltInRegistries.BLOCK, key, asset.sharedOnly()
                ? new FurnitureBlock.SharedAsset(properties, asset) : new FurnitureBlock(properties, asset));
        BLOCKS.put(asset.id(), block);
    }

    public static Collection<FurnitureBlock> blocks() { return java.util.Collections.unmodifiableCollection(BLOCKS.values()); }
    public static FurnitureBlock get(String id) { return BLOCKS.get(id); }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", path);
    }
}
