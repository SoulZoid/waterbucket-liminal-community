package dev.waterbucket.liminal.client.foundation;

import com.google.gson.Gson;
import dev.waterbucket.liminal.client.LiminalClient;
import dev.waterbucket.liminal.foundation.Drawer;
import dev.waterbucket.liminal.foundation.DrawerLoot;
import dev.waterbucket.liminal.foundation.FoundationCatalog;
import dev.waterbucket.liminal.foundation.FurnitureBlock;
import dev.waterbucket.liminal.foundation.FurnitureCellBlock;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import net.minecraft.client.Minecraft;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.Renderer;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.SpriteGetter;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

public final class FoundationModels {
    private record Triangle(int material, int node, float[] vertices) {}
    private record MaterialSpec(String albedo, float[] baseColor, float[] emissiveFactor, boolean doubleSided, String alphaMode) {}
    private record Node(String name, int parent) {}
    private record AssetModel(int version, MaterialSpec[] materials, Triangle[] triangles, Node[] nodes) {}

    private FoundationModels() {}

    public static void register() {
        ModelLoadingPlugin.register(plugin -> {
            var assets = new ConcurrentHashMap<FurnitureBlock, Loaded>();
            plugin.modifyBlockModelAfterBake().register((original, context) -> {
                var state = context.state();
                if (state.getBlock() instanceof FurnitureCellBlock) return new CellModel(original);
                if (!(state.getBlock() instanceof FurnitureBlock block)
                        || block.usesLegacyCells() && state.getValue(FurnitureBlock.PART) != 0) return original;
                Loaded asset = assets.computeIfAbsent(block, key -> load(key, context.baker().sprites()));
                return new Model(block.asset(), asset, state.getValue(FurnitureBlock.TURN),
                        block.usesLegacyCells() ? state.getValue(FurnitureBlock.OFFSET_X) / 4f : 0,
                        block.usesLegacyCells() ? state.getValue(FurnitureBlock.OFFSET_Z) / 4f : 0);
            });
        });
    }

    private record CellModel(BlockStateModel fallback) implements BlockStateModel {
        @Override
        public void collectParts(RandomSource random, List<BlockModelPart> results) {}

        @Override
        public TextureAtlasSprite particleIcon() { return fallback.particleIcon(); }

        @Override
        public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state,
                              RandomSource random, java.util.function.Predicate<Direction> cullTest) {
            if (!(level.getBlockEntityRenderData(pos) instanceof List<?> members)) return;
            var renderer = Minecraft.getInstance().getBlockRenderer();
            for (var entry : members) {
                if (!(entry instanceof FurnitureInstance instance) || !instance.anchor().equals(pos)) continue;
                var modelState = instance.model().state(instance.turn(), 0, 0, 0);
                var model = renderer.getBlockModel(modelState);
                var offset = instance.position().subtract(pos.getX(), pos.getY(), pos.getZ());
                var scale = instance.scale();
                var pose = dev.waterbucket.liminal.foundation.Interactive.pose(instance);
                boolean fixture = instance.model().asset().id().equals("f120_recessed_fixture");
                var center = BlockPos.containing(instance.renderBounds().getCenter());
                boolean powered = fixture && level.getBlockState(
                        center.offset(instance.turn() == 1 ? 1 : 0, 0, instance.turn() == 0 ? 1 : 0))
                        .getLightEmission() > 0;
                int row = Drawer.count(instance) == 0 ? 0 : Drawer.row(instance);
                var slide = row > 0 ? slide(instance) : Vec3.ZERO;
                out.pushTransform(quad -> {
                    boolean slides = row > 0 && quad.tag() == -row;
                    for (int i = 0; i < 4; i++) {
                        if (pose != null) {
                            var v = pose.apply(quad.x(i),quad.y(i),quad.z(i),false).add(offset);
                            quad.pos(i,(float)v.x,(float)v.y,(float)v.z);
                            if (quad.hasNormal(i)) {
                                var n = pose.apply(quad.normalX(i),quad.normalY(i),quad.normalZ(i),true);
                                quad.normal(i,(float)n.x,(float)n.y,(float)n.z);
                            }
                            continue;
                        }
                        quad.pos(i, (quad.x(i) + (slides ? (float) slide.x : 0)) * (float) scale.x + (float) offset.x,
                                quad.y(i) * (float) scale.y + (float) offset.y,
                                (quad.z(i) + (slides ? (float) slide.z : 0)) * (float) scale.z + (float) offset.z);
                        if ((scale.x != 1 || scale.y != 1 || scale.z != 1) && quad.hasNormal(i)) {
                            var normal = new net.minecraft.world.phys.Vec3(quad.normalX(i) / scale.x,
                                    quad.normalY(i) / scale.y, quad.normalZ(i) / scale.z).normalize();
                            quad.normal(i, (float) normal.x, (float) normal.y, (float) normal.z);
                        }
                    }
                    if (fixture && quad.tag() > 0) {
                        quad.material(Renderer.get().materialFinder().copyFrom(quad.material()).emissive(powered).find());
                        for (int i = 0; i < 4; i++) quad.lightmap(i, powered ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : 0);
                    }
                    return true;
                });
                try {
                    model.emitQuads(out, level, pos, modelState, random, cullTest);
                    if (pose != null && DrawerLoot.present(instance,1)) {
                        spareCell(out,instance,1,null);
                    } else if (slide != Vec3.ZERO && DrawerLoot.present(instance, row)) {
                        spareCell(out, instance, row, null);
                    }
                } finally {
                    out.popTransform();
                }
            }
        }
    }

    public static Vec3 slide(FurnitureInstance instance) {
        double travel = Drawer.extension(instance);
        if (travel == 0) return Vec3.ZERO;
        return switch (instance.turn()) {
            case 1 -> new Vec3(-travel, 0, 0);
            case 2 -> new Vec3(0, 0, -travel);
            case 3 -> new Vec3(travel, 0, 0);
            default -> new Vec3(0, 0, travel);
        };
    }

    /** Preserve row boundaries before the flashlight joins coplanar triangles. */
    public static List<List<BakedQuad>> drawerGroups(BlockStateModel baked) {
        if (!(baked instanceof Model model) || model.mesh.rows == null) return List.of();
        var part = model.bake();
        var groups = new ArrayList<List<BakedQuad>>();
        int q = 0;
        for (var triangle : model.mesh.spec.triangles) {
            int row = model.mesh.rows[triangle.node];
            while (groups.size() <= row) groups.add(new ArrayList<>());
            groups.get(row).add(part.quads.get(q++));
            if (model.mesh.spec.materials[triangle.material].doubleSided) groups.get(row).add(part.quads.get(q++));
        }
        return groups;
    }

    public static List<BakedQuad> cellReceivers(FurnitureInstance instance, int row) {
        if (!DrawerLoot.present(instance, row) || Renderer.get() == null) return List.of();
        var faces = new ArrayList<BakedQuad>(24);
        spareCell(Renderer.get().mutableMesh().emitter(), instance, row, faces);
        return faces;
    }

    private static Material cellSurface(String name) {
        return new Material(TextureAtlas.LOCATION_BLOCKS, FoundationCatalog.id("block/cell_" + name));
    }

    private static final Material SHELL = cellSurface("shell");
    private static final Material CAP = cellSurface("cap");
    private static final Material STRIPE = cellSurface("stripe");

    // Match the shell, end cap, stripe and contact in field_cell.json. The same tagged
    // translation, scale and anchor transform is applied to both tray and contents.
    private static void spareCell(QuadEmitter out, FurnitureInstance instance, int row, List<BakedQuad> faces) {
        var pose = dev.waterbucket.liminal.foundation.Interactive.pose(instance);
        var local = pose == null ? null : pose.part().anchors().get("storage");
        float base = local == null ? (float) Drawer.base(instance,row) : (float)(local[1]-pose.part().offset()[1]);
        float z = local == null ? (float) DrawerLoot.CELL_Z : (float)(local[2]-pose.part().offset()[2]);
        cellPart(out, instance, row, faces, SHELL, .195f, base + .003f, z - .062f, .265f, base + .062f, z + .048f);
        cellPart(out, instance, row, faces, CAP, .19f, base, z - .075f, .27f, base + .065f, z - .062f);
        cellPart(out, instance, row, faces, STRIPE, .19f, base, z + .048f, .27f, base + .065f, z + .066f);
        cellPart(out, instance, row, faces, CAP, .21f, base + .014f, z + .066f, .25f, base + .051f, z + .075f);
    }

    private static void cellPart(QuadEmitter out, FurnitureInstance instance, int row, List<BakedQuad> faces, Material material,
                                 float x0, float y0, float z0, float x1, float y1, float z1) {
        var sprite = material.sprite();
        var pose = dev.waterbucket.liminal.foundation.Interactive.pose(instance);
        if (pose != null) {
            float shift = (float)(pose.part().anchors().get("storage")[0]-pose.part().offset()[0]-.23);
            x0 += shift;
            x1 += shift;
        }
        int turn = instance.turn();
        var asset = instance.model().asset();
        float ax = (float) asset.x(turn, x0, z0), az = (float) asset.z(turn, x0, z0);
        float bx = (float) asset.x(turn, x1, z1), bz = (float) asset.z(turn, x1, z1);
        for (Direction face : Direction.values()) {
            out.square(face, 0, 0, 1, 1, 0).spriteBake(sprite, QuadEmitter.BAKE_LOCK_UV);
            out.cullFace(null).nominalFace(face).color(-1, -1, -1, -1).tag(-row);
            for (int i = 0; i < 4; i++) {
                out.normal(i, face.getStepX(), face.getStepY(), face.getStepZ());
                out.pos(i, out.x(i) == 0 ? Math.min(ax, bx) : Math.max(ax, bx),
                        out.y(i) == 0 ? y0 : y1, out.z(i) == 0 ? Math.min(az, bz) : Math.max(az, bz));
            }
            if (faces != null) faces.add(out.toBakedQuad(sprite));
            out.emit();
        }
    }

    private record Loaded(AssetModel spec, TextureAtlasSprite[] sprites, int[] rows) {}

    // Resolve the imported hierarchy once per asset. Body-mounted slide rails have
    // drawer numbers in their names but are not children of the moving assembly.
    private static int[] drawerRows(Node[] nodes) {
        if (nodes == null) return null;
        int[] rows = new int[nodes.length];
        for (int i = 0; i < nodes.length; i++) {
            var node = nodes[i];
            rows[i] = switch (node.name) {
                case "Drawer_01" -> 1;
                case "Drawer_02" -> 2;
                case "Drawer_03" -> 3;
                case "Drawer_04" -> 4;
                default -> node.parent >= 0 && node.parent < i ? rows[node.parent] : 0;
            };
        }
        return rows;
    }

    private static Loaded load(FurnitureBlock block, SpriteGetter getter) {
        String name = block.asset().id();
        String file = "/assets/waterbucket_liminal/foundation/" + name + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(LiminalClient.class.getResourceAsStream(file)), StandardCharsets.UTF_8)) {
            var model = new Gson().fromJson(reader, AssetModel.class);
            if (model.version != 1) throw new IllegalArgumentException("Unknown furniture mesh version for " + name);
            var sprites = new TextureAtlasSprite[model.materials.length];
            for (int i = 0; i < sprites.length; i++) {
                String albedo = model.materials[i].albedo;
                sprites[i] = getter.get(new Material(TextureAtlas.LOCATION_BLOCKS, ResourceLocation.parse(
                        albedo == null ? "waterbucket_liminal:block/cell_neutral" : albedo)), () -> name);
            }
            return new Loaded(model, sprites, name.endsWith("_filing_cabinet") ? drawerRows(model.nodes) : null);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private static final class Model implements BlockStateModel {
        final FoundationCatalog.Asset size;
        final Loaded mesh;
        final int turn;
        final float x, z;
        private volatile Part part;

        Model(FoundationCatalog.Asset size, Loaded mesh, int turn, float x, float z) {
            this.size = size;
            this.mesh = mesh;
            this.turn = turn;
            this.x = x;
            this.z = z;
        }

        @Override
        public void collectParts(RandomSource random, List<BlockModelPart> results) {
            var result = part;
            if (result == null) result = bake();
            results.add(result);
        }

            @Override
        public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state,
                              RandomSource random, java.util.function.Predicate<Direction> cullTest) {
            var result = part;
            if (result == null) result = bake();
            if (result.geometry == null) BlockStateModel.super.emitQuads(out, level, pos, state, random, cullTest);
            else result.geometry.outputTo(out);
        }

        private synchronized Part bake() {
            if (part != null) return part;
            var quads = new ArrayList<BakedQuad>(mesh.spec.triangles.length);
            var renderer = Renderer.get();
            var geometry = renderer == null ? null : renderer.mutableMesh();
            var materials = new net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial[mesh.spec.materials.length];
            if (renderer != null) {
                for (int i = 0; i < materials.length; i++) {
                    var blend = switch (mesh.spec.materials[i].alphaMode) {
                        case "MASK" -> BlendMode.CUTOUT_MIPPED;
                        case "BLEND" -> BlendMode.TRANSLUCENT;
                        default -> BlendMode.SOLID;
                    };
                    materials[i] = renderer.materialFinder().blendMode(blend).find();
                }
            }
            for (var triangle : mesh.spec.triangles) {
                int row = mesh.rows == null ? 0 : mesh.rows[triangle.node];
                var front = quad(triangle, false);
                quads.add(front);
                if (geometry != null) emit(geometry.emitter(), front, materials[triangle.material], row);
                if (mesh.spec.materials[triangle.material].doubleSided) {
                    var back = quad(triangle, true);
                    quads.add(back);
                    if (geometry != null) emit(geometry.emitter(), back, materials[triangle.material], row);
                }
            }
            part = new Part(List.copyOf(quads), particleIcon(), geometry == null ? null : geometry.immutableCopy());
            return part;
        }

        private BakedQuad quad(Triangle triangle, boolean flip) {
            int[] baked = new int[32];
            var sprite = mesh.sprites[triangle.material];
            var material = mesh.spec.materials[triangle.material];
            float[] data = triangle.vertices;
            int color = channel(material.baseColor[3]) << 24 | channel(material.baseColor[2]) << 16
                    | channel(material.baseColor[1]) << 8 | channel(material.baseColor[0]);
            int emission = Math.round(15 * Math.clamp(Math.max(material.emissiveFactor[0],
                    Math.max(material.emissiveFactor[1], material.emissiveFactor[2])), 0, 1));
            float normalX = 0, normalY = 0, normalZ = 0;
            for (int i = 0; i < 4; i++) {
                int vertex = Math.min(i, 2);
                if (flip && vertex != 0) vertex = 3 - vertex;
                int source = vertex * 8, target = i * 8;
                float px = data[source], pz = data[source + 2];
                baked[target] = Float.floatToRawIntBits((float) size.x(turn, px, pz) + x);
                baked[target + 1] = Float.floatToRawIntBits(data[source + 1]);
                baked[target + 2] = Float.floatToRawIntBits((float) size.z(turn, px, pz) + z);
                baked[target + 3] = color;
                baked[target + 4] = Float.floatToRawIntBits(sprite.getU(data[source + 6]));
                baked[target + 5] = Float.floatToRawIntBits(sprite.getV(data[source + 7]));
                float nx = data[source + 3], nz = data[source + 5];
                float tx = switch (turn) { case 1 -> -nz; case 2 -> -nx; case 3 -> nz; default -> nx; };
                float tz = switch (turn) { case 1 -> nx; case 2 -> -nz; case 3 -> -nx; default -> nz; };
                float ty = data[source + 4];
                if (flip) { tx = -tx; ty = -ty; tz = -tz; }
                baked[target + 7] = packedNormal(tx) | packedNormal(ty) << 8 | packedNormal(tz) << 16;
                normalX += tx;
                normalY += ty;
                normalZ += tz;
            }
            return new BakedQuad(baked, -1, Direction.getApproximateNearest(normalX, normalY, normalZ), sprite, true, emission);
        }

        @Override
        public TextureAtlasSprite particleIcon() { return mesh.sprites[0]; }
    }

    private static void emit(QuadEmitter out, BakedQuad quad, net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial material, int row) {
        out.fromVanilla(quad, material, null);
        out.tag(row > 0 ? -row : quad.lightEmission());
        for (int i = 0; i < 4; i++) {
            int normal = quad.vertices()[i * 8 + 7];
            out.normal(i, (byte) normal / 127f, (byte) (normal >>> 8) / 127f, (byte) (normal >>> 16) / 127f);
            out.lightmap(i, net.minecraft.client.renderer.LightTexture.pack(quad.lightEmission(), 0));
        }
        out.emit();
    }

    private record Part(List<BakedQuad> quads, TextureAtlasSprite particleIcon, Mesh geometry) implements BlockModelPart {
        @Override public List<BakedQuad> getQuads(Direction face) { return face == null ? quads : List.of(); }
        @Override public boolean useAmbientOcclusion() { return true; }
    }

    private static int channel(float value) { return Math.round(Math.clamp(value, 0, 1) * 255); }
    private static int packedNormal(float value) { return Math.round(Math.clamp(value, -1, 1) * 127) & 255; }
}
