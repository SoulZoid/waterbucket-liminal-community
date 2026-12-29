package dev.waterbucket.liminal.client.rendering;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.waterbucket.liminal.client.foundation.FoundationModels;
import dev.waterbucket.liminal.foundation.Drawer;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.foundation.FoundationLab;
import dev.waterbucket.liminal.foundation.FurnitureBlock;
import dev.waterbucket.liminal.foundation.FurnitureCellBlock;
import dev.waterbucket.liminal.foundation.FurnitureInstance;
import dev.waterbucket.liminal.foundation.SharedFurniture;
import dev.waterbucket.liminal.optics.FlashlightOptics;
import java.util.ArrayList;
import java.util.List;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Adds the moving beam to block atlas geometry, independently of the cached terrain lighting. */
public final class FlashlightBlocks {
    private static final int RANGE = (int) FlashlightOptics.RANGE;
    private static final int SCAN_RANGE = RANGE + 3;
    private static final int MAX_SHADOW_MODELS = 96;
    private static final int MAX_REFINED_QUADS = 96;
    private static final int MAX_LIT_MODELS = 480;
    private static final Direction[] FACES = Direction.values();
    private static final RenderType LIGHT = RenderType.create("liminal_flashlight_blocks", 65536, false, false,
            RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                    .withLocation(ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "pipeline/flashlight_blocks"))
                    .withShaderDefine("NO_CARDINAL_LIGHTING").withShaderDefine("NO_OVERLAY")
                    .withShaderDefine("EMISSIVE").withShaderDefine("ALPHA_CUTOUT", .1f)
                    .withBlend(BlendFunction.LIGHTNING).withColorWrite(true, false).withDepthWrite(false)
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).withDepthBias(-1, -1).build(),
            RenderType.CompositeState.builder().setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED)
                    .setLightmapState(RenderStateShard.LIGHTMAP).createCompositeState(false));

    private final List<Model> models = new ArrayList<>();
    private final java.util.Map<BlockStateModel, List<List<BakedQuad>>> receivers = new java.util.IdentityHashMap<>();
    private Long2ObjectOpenHashMap<Model> indexed = new Long2ObjectOpenHashMap<>();
    private final Model[] shadows = new Model[MAX_SHADOW_MODELS];
    private final RandomSource random = RandomSource.create();
    private ClientLevel scannedLevel;
    private boolean scannedTerrain;
    private BlockPos scannedEye;
    private long scannedRevision;
    private long shadowRevision = Long.MIN_VALUE;
    private int shadowCount;
    private int refined;

    private static final class Model {
        final BlockPos pos;
        final BlockState state;
        final AABB bounds;
        final double x, y, z, radius;
        final boolean opaque;
        BlockStateModel baked;
        List<FurnitureInstance> members = List.of();
        List<Face> faces = List.of();
        long geometryRevision = Long.MIN_VALUE;
        double dx, dy, dz, distanceSquared;

        Model(BlockPos pos, BlockState state, ClientLevel level) {
            this.pos = pos;
            this.state = state;
            var shape = state.getBlock() instanceof FurnitureBlock furniture
                    ? furniture.opticalShape(state) : state.getBlock() instanceof FurnitureCellBlock cell
                    ? cell.opticalShape(level, pos) : state.getShape(level, pos);
            opaque = (LiminalBlocks.hasDetailedModel(state) || state.getBlock() instanceof FurnitureCellBlock) && !shape.isEmpty() && !LiminalBlocks.isGlassPartition(state);
            bounds = new AABB(pos).inflate(state.getBlock() instanceof FurnitureCellBlock ? 4 : .4);
            AABB shapeBounds = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
            x = (shapeBounds.minX + shapeBounds.maxX) * .5;
            y = (shapeBounds.minY + shapeBounds.maxY) * .5;
            z = (shapeBounds.minZ + shapeBounds.maxZ) * .5;
            radius = shapeBounds.getCenter().distanceTo(new Vec3(shapeBounds.maxX, shapeBounds.maxY, shapeBounds.maxZ));
        }
    }

    public void clear() {
        scannedLevel = null;
        models.clear();
        receivers.clear();
        indexed.clear();
        shadowCount = 0;
        shadowRevision = Long.MIN_VALUE;
        java.util.Arrays.fill(shadows, null);
    }

    public void prepare(WorldRenderContext context, boolean terrain) {
        refined = 0;
        if (!FlashlightLight.visibleBeam()) {
            shadowCount = 0;
            return;
        }
        var level = context.world();
        Vec3 eye = FlashlightLight.eye();
        long revision = FlashlightLight.worldRevision();
        if (scannedLevel != level || scannedTerrain != terrain || scannedRevision != revision || !scannedEye.closerToCenterThan(eye, 3.75)) {
            scan(level, BlockPos.containing(eye), terrain);
            shadowRevision = Long.MIN_VALUE;
        }
        long beam = FlashlightLight.beamRevision();
        if (shadowRevision == beam) return;
        shadowRevision = beam;
        shadowCount = 0;
        for (var model : models) {
            if (!model.opaque) continue;
            double x = model.x - eye.x, y = model.y - eye.y, z = model.z - eye.z;
            double distanceSquared = x * x + y * y + z * z;
            if (distanceSquared < RANGE * RANGE && FlashlightLight.inBeam(x, y, z, model.radius)) {
                model.dx = x;
                model.dy = y;
                model.dz = z;
                model.distanceSquared = distanceSquared;
                shadows[shadowCount++] = model;
                if (shadowCount == MAX_SHADOW_MODELS) break;
            }
        }
    }

    /** Only add samples to quads whose beam rays could cross a model's outline. */
    public boolean refine(double x, double y, double z, double radius) {
        if (refined >= MAX_REFINED_QUADS || shadowCount == 0) return false;
        if (!FlashlightLight.inBeam(x, y, z, radius)) return false;
        double lengthSquared = x * x + y * y + z * z;
        if (lengthSquared < .001) return false;
        double inverseLengthSquared = 1 / lengthSquared;
        for (int i = 0; i < shadowCount; i++) {
            var shadow = shadows[i];
            double dot = shadow.dx * x + shadow.dy * y + shadow.dz * z;
            if (dot <= 0 || dot >= lengthSquared) continue;
            double fraction = dot * inverseLengthSquared;
            double reach = shadow.radius + fraction * radius;
            if (shadow.distanceSquared - dot * fraction <= reach * reach) {
                refined++;
                return true;
            }
        }
        return false;
    }

    private void scan(ClientLevel level, BlockPos center, boolean terrain) {
        if (scannedLevel != level) clear();
        scannedLevel = level;
        scannedTerrain = terrain;
        scannedEye = center;
        scannedRevision = FlashlightLight.worldRevision();
        boolean lab = level.dimension().equals(Benchmark.KEY)
                && FoundationLab.contains(center.getX(), center.getY(), center.getZ());
        java.util.function.Predicate<BlockState> receiver = state -> state.getRenderShape() == RenderShape.MODEL
                && (terrain || state.getBlock() instanceof FurnitureCellBlock || LiminalBlocks.hasDetailedModel(state)
                        || lab && FoundationLab.shell(state));
        var previous = indexed;
        indexed = new Long2ObjectOpenHashMap<>();
        models.clear();
        int minY = Math.max(level.getMinY(), center.getY() - SCAN_RANGE);
        int maxY = Math.min(level.getMaxY() - 1, center.getY() + SCAN_RANGE);
        for (int cx = (center.getX() - SCAN_RANGE) >> 4; cx <= (center.getX() + SCAN_RANGE) >> 4; cx++) {
            for (int cz = (center.getZ() - SCAN_RANGE) >> 4; cz <= (center.getZ() + SCAN_RANGE) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
                    var section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                    if (!section.maybeHas(receiver)) continue;
                    int left = Math.max(cx << 4, center.getX() - SCAN_RANGE);
                    int right = Math.min((cx << 4) + 15, center.getX() + SCAN_RANGE);
                    int front = Math.max(cz << 4, center.getZ() - SCAN_RANGE);
                    int back = Math.min((cz << 4) + 15, center.getZ() + SCAN_RANGE);
                    int top = Math.min((sy << 4) + 15, maxY);
                    for (int wy = Math.max(sy << 4, minY); wy <= top; wy++)
                    for (int wz = front; wz <= back; wz++)
                    for (int wx = left; wx <= right; wx++) {
                        var state = section.getBlockState(wx & 15, wy & 15, wz & 15);
                        if (!receiver.test(state)) continue;
                        long key = BlockPos.asLong(wx, wy, wz);
                        Model candidate = previous.get(key);
                        if (candidate == null || candidate.state != state) {
                            candidate = new Model(new BlockPos(wx, wy, wz), state, level);
                        }
                        indexed.put(key, candidate);
                        models.add(candidate);
                    }
                }
            }
        }
        models.sort(java.util.Comparator.comparingDouble(model -> center.distSqr(model.pos)));
    }

    public void draw(WorldRenderContext context) {
        if (!FlashlightLight.visibleBeam() || context.consumers() == null) return;
        var client = Minecraft.getInstance();
        var level = context.world();
        Vec3 eye = FlashlightLight.eye();
        var pose = context.matrixStack().last();
        var out = context.consumers().getBuffer(LIGHT);
        int count = 0;
        long world = FlashlightLight.worldRevision();
        long beam = FlashlightLight.beamRevision();
        for (var model : models) {
            var pos = model.pos;
            boolean shared = model.state.getBlock() instanceof FurnitureCellBlock;
            if (!FlashlightLight.inBeam(model.x - eye.x, model.y - eye.y, model.z - eye.z,
                        shared ? 3 : Math.max(1.2, model.radius))
                    || !client.levelRenderer.isSectionCompiled(pos)
                    || context.frustum() != null && !context.frustum().isVisible(model.bounds)) continue;
            var state = model.state;
            if (state.getRenderShape() != RenderShape.MODEL) continue;
            var baked = client.getBlockRenderer().getBlockModel(state);
            var members = shared ? SharedFurniture.at(level, pos) : List.<FurnitureInstance>of();
            if (model.baked != baked || model.geometryRevision != world || model.members != members) {
                if (model.baked != baked || model.members != members) {
                    model.baked = baked;
                    model.members = members;
                    model.faces = shared ? extractShared(model, client) : extract(model);
                }
                for (var face : model.faces) {
                    face.visible = face.cull == null || Block.shouldRenderFace(state, level.getBlockState(pos.relative(face.cull)), face.cull);
                }
                model.geometryRevision = world;
            }
            for (var face : model.faces) if (face.visible) face.draw(out, pose, context.camera().getPosition(), beam);
            if (!model.faces.isEmpty() && ++count == MAX_LIT_MODELS) break;
        }
    }

    private List<Face> extractShared(Model model, Minecraft client) {
        var faces = new ArrayList<Face>();
        for (var instance : model.members) {
            if (!instance.anchor().equals(model.pos)) continue;
            var state = instance.model().state(instance.turn(), 0, 0, 0);
            var baked = client.getBlockRenderer().getBlockModel(state);
            // Cache by rotated model only. Changing a tray position never adds cache entries.
            var groups = receivers.computeIfAbsent(baked, key -> {
                var rows = FoundationModels.drawerGroups(key);
                if (!rows.isEmpty()) return rows.stream().map(PlanarReceivers::join).toList();
                random.setSeed(state.getSeed(model.pos));
                return List.of(key.collectParts(random).stream().flatMap(part ->
                        PlanarReceivers.join(part.getQuads(null)).stream()).toList());
            });
            var scale = instance.scale();
            int row = groups.size() > 1 ? Drawer.row(instance) : 0;
            var offset = row > 0 ? FoundationModels.slide(instance) : Vec3.ZERO;
            for (int group = 0; group < groups.size(); group++) {
                boolean moving = group == row && offset != Vec3.ZERO;
                var origin = moving ? instance.position().add(offset.multiply(scale)) : instance.position();
                for (var quad : groups.get(group)) faces.add(new Face(origin, quad, null, scale));
                if (moving) {
                    for (var quad : FoundationModels.cellReceivers(instance, row)) {
                        faces.add(new Face(origin, quad, null, scale));
                    }
                }
            }
        }
        return faces;
    }

    private List<Face> extract(Model model) {
        var result = new ArrayList<Face>();
        var pos = model.pos;
        random.setSeed(model.state.getSeed(pos));
        var origin = Vec3.atLowerCornerOf(pos).add(model.state.getOffset(pos));
        for (var part : model.baked.collectParts(random)) {
            for (var quad : part.getQuads(null)) result.add(new Face(origin, quad, null, null));
            for (var face : FACES) {
                for (var quad : part.getQuads(face)) result.add(new Face(origin, quad, face, null));
            }
        }
        return result;
    }

    private static final class Face {
        final Direction cull;
        final Vec3 center, surfaceNormal;
        final double radius;
        final int across, down;
        final boolean shared, triangle;
        final int opacity, red, green, blue;
        final Vec3[] points, targets, normals;
        final float[] u, v;
        final int[] alpha;
        boolean visible, lit;
        long lastBeam = Long.MIN_VALUE;

        Face(Vec3 origin, BakedQuad quad, Direction cull, Vec3 scale) {
            this.cull = cull;
            this.shared = scale != null;
            if (scale == null) scale = new Vec3(1, 1, 1);
            int color = shared ? quad.vertices()[3] : -1;
            this.opacity = color >>> 24;
            this.red = color & 255;
            this.green = ((color >>> 8) & 255) * 251 / 255;
            this.blue = ((color >>> 16) & 255) * 245 / 255;
            int[] data = quad.vertices();
            int stride = data.length / 4;
            var corners = new Vec3[4];
            var us = new float[4];
            var vs = new float[4];
            Vec3 sum = Vec3.ZERO;
            var vertexNormals = new Vec3[4];
            for (int i = 0; i < 4; i++) {
                int address = i * stride;
                corners[i] = origin.add(Float.intBitsToFloat(data[address]) * scale.x, Float.intBitsToFloat(data[address + 1]) * scale.y,
                        Float.intBitsToFloat(data[address + 2]) * scale.z);
                sum = sum.add(corners[i]);
                if (shared) {
                    int packed = data[address + 7];
                    vertexNormals[i] = new Vec3((byte) packed / scale.x, (byte) (packed >>> 8) / scale.y,
                            (byte) (packed >>> 16) / scale.z).normalize();
                }
                us[i] = Float.intBitsToFloat(data[address + 4]);
                vs[i] = Float.intBitsToFloat(data[address + 5]);
            }
            center = sum.scale(.25);
            surfaceNormal = corners[1].subtract(corners[0]).cross(corners[2].subtract(corners[0])).normalize();
            double extent = 0;
            for (var corner : corners) extent = Math.max(extent, center.distanceToSqr(corner));
            radius = Math.sqrt(extent);
            triangle = shared && corners[2].equals(corners[3]);
            // Mismatched subdivisions of a degenerate quad leave T-junctions along
            // the diagonal. Use a regular barycentric grid for imported triangles.
            if (triangle) {
                double longest = Math.max(corners[0].distanceToSqr(corners[1]),
                        Math.max(corners[1].distanceToSqr(corners[2]), corners[2].distanceToSqr(corners[0])));
                across = down = longest > .2 ? 3 : 1;
            } else {
                across = subdivisions(corners[0].distanceTo(corners[1]));
                down = subdivisions(corners[0].distanceTo(corners[3]));
            }
            int count = (across + 1) * (down + 1);
            points = new Vec3[count];
            targets = new Vec3[count];
            normals = new Vec3[count];
            u = new float[count];
            v = new float[count];
            alpha = new int[count];
            for (int y = 0; y <= down; y++) for (int x = 0; x <= (triangle ? across - y : across); x++) {
                float s = x / (float) across, t = y / (float) down;
                int i = y * (across + 1) + x;
                if (triangle) {
                    points[i] = corners[0].add(corners[1].subtract(corners[0]).scale(s))
                            .add(corners[2].subtract(corners[0]).scale(t));
                    var first = vertexNormals[0];
                    normals[i] = first.add(vertexNormals[1].subtract(first).scale(s))
                            .add(vertexNormals[2].subtract(first).scale(t)).normalize();
                    u[i] = us[0] + s * (us[1] - us[0]) + t * (us[2] - us[0]);
                    v[i] = vs[0] + s * (vs[1] - vs[0]) + t * (vs[2] - vs[0]);
                } else {
                    points[i] = corners[0].lerp(corners[1], s).lerp(corners[3].lerp(corners[2], s), t);
                    normals[i] = shared ? vertexNormals[0].lerp(vertexNormals[1], s)
                            .lerp(vertexNormals[3].lerp(vertexNormals[2], s), t).normalize() : surfaceNormal;
                    u[i] = (1 - t) * Mth.lerp(s, us[0], us[1]) + t * Mth.lerp(s, us[3], us[2]);
                    v[i] = (1 - t) * Mth.lerp(s, vs[0], vs[1]) + t * Mth.lerp(s, vs[3], vs[2]);
                }
                // Bias the ray origin on block faces away from their own edges.
                targets[i] = shared ? points[i] : points[i].lerp(center, .008).add(surfaceNormal.scale(.006));
            }
        }

        void draw(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, long beam) {
            if (lastBeam != beam) {
                lastBeam = beam;
                lit = false;
                Vec3 source = FlashlightLight.eye();
                double x = source.x - center.x, y = source.y - center.y, z = source.z - center.z;
                double facing = surfaceNormal.x * x + surfaceNormal.y * y + surfaceNormal.z * z;
                if (facing <= 0 || !FlashlightLight.inBeam(-x, -y, -z, radius)) return;
                double inverseDistance = 1 / Math.sqrt(x * x + y * y + z * z);
                for (int i = 0; i < targets.length; i++) {
                    if (targets[i] == null) continue;
                    var shading = normals[i];
                    double shadedFacing = Math.max(facing * .25, shading.x * x + shading.y * y + shading.z * z);
                    double diffuse = Math.sqrt(Math.clamp(shadedFacing * inverseDistance, 0, 1));
                    double energy = FlashlightLight.surfaceEnergy(points[i]);
                    if (energy > 0) {
                        if (shared) energy *= FlashlightLight.meshVisibility(targets[i], surfaceNormal);
                        else energy *= FlashlightLight.detailedVisibility(targets[i]);
                    }
                    alpha[i] = (int) Math.round(opacity * Math.min(.82, energy * diffuse * .78));
                    lit |= alpha[i] != 0;
                }
                if (FlashlightLight.raysLimited()) lastBeam = Long.MIN_VALUE;
            }
            if (!lit) return;
            for (int y = 0; y < down; y++) for (int x = 0; x < (triangle ? across - y : across); x++) {
                int a = y * (across + 1) + x, b = a + 1, d = a + across + 1, c = d + 1;
                if (triangle) {
                    emit(out, pose, eye, a, b, d, d);
                    if (x + y + 1 < across) emit(out, pose, eye, b, c, d, d);
                } else {
                    emit(out, pose, eye, a, b, c, d);
                }
            }
        }

        private void emit(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, int a, int b, int c, int d) {
            if ((alpha[a] | alpha[b] | alpha[c] | alpha[d]) == 0) return;
            vertex(out, pose, eye, a);
            vertex(out, pose, eye, b);
            vertex(out, pose, eye, c);
            vertex(out, pose, eye, d);
        }

        private void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, int i) {
            var p = points[i];
            double offset = shared ? .00045 : 0;
            out.addVertex(pose, (float) (p.x - eye.x + surfaceNormal.x * offset),
                            (float) (p.y - eye.y + surfaceNormal.y * offset),
                            (float) (p.z - eye.z + surfaceNormal.z * offset))
                    .setColor(red, green, blue, alpha[i]).setUv(u[i], v[i])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                    .setNormal((float) normals[i].x, (float) normals[i].y, (float) normals[i].z);
        }
    }

    private static int subdivisions(double length) {
        return Math.clamp((int) Math.ceil(length * 2), 1, 4);
    }
}
