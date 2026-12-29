package dev.waterbucket.liminal.client.benchmark;

import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.equipment.Camcorder;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.capture.FrameCapture;
import dev.waterbucket.liminal.survival.CameraMode;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import dev.waterbucket.liminal.benchmark.Benchmark;
import dev.waterbucket.liminal.dimension.ComplexDimension;
import dev.waterbucket.liminal.dimension.Pocket;
import dev.waterbucket.liminal.foundation.FoundationLab;
import dev.waterbucket.liminal.generation.Architect;
import dev.waterbucket.liminal.generation.NativeRoom;
import dev.waterbucket.liminal.generation.PassageGeometry;
import dev.waterbucket.liminal.network.RoomView;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.HashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import dev.waterbucket.liminal.client.rendering.FlashlightBlocks;
import dev.waterbucket.liminal.client.rendering.FlashlightLight;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

public final class BenchRenderer {
    private final RenderType architecture = RenderType.entityCutoutNoCull(texture("benchmark_atlas"));
    private final RenderType waterFallback = RenderType.entityTranslucent(texture("benchmark_water"));
    private final RenderType halo = RenderType.entityTranslucent(texture("cold_halo"));
    private final FlashlightBlocks flashlightBlocks = new FlashlightBlocks();
    private final WaterPass waterPass = new WaterPass();
    private BenchScene scene;
    private RoomView roomView = RoomView.EMPTY;
    private final OfficeChunkSync officeSync = new OfficeChunkSync();
    private RoomView renderedFloor = RoomView.EMPTY;
    private List<Section> floorSections = List.of();
    private Section benchmarkSection;
    private final List<Section> visibleSections = new ArrayList<>();

    private enum Pass { OPAQUE, HALO, WATER }
    private static final int SHADOW_GRID = 4;
    private static final int GRID_SIDE = SHADOW_GRID + 1;

    private record Ambient(BenchQuality quality, float power) {}

    private static final class BeamQuad {
        final BenchScene.Point[] points = new BenchScene.Point[GRID_SIDE * GRID_SIDE];
        final Vec3[] targets = new Vec3[points.length];
        final int[] colors = new int[points.length];
        long revision = Long.MIN_VALUE;
    }
    private int baseY = Benchmark.BASE;
    private Section section;
    private int frame;

    private static final class Section {
        final BenchScene scene;
        final int x, z;
        final AABB bounds;
        final AABB[] slices;
        final boolean[] visibleSlices;
        final EnumMap<BenchQuality, int[]> baked = new EnumMap<>(BenchQuality.class);
        final int[] waterColors, waterFrames;
        final HashMap<Ambient, int[]> ambientColors = new HashMap<>();
        final Int2ObjectOpenHashMap<BeamQuad> refined = new Int2ObjectOpenHashMap<>();
        final int[] beamColors;
        final int[] beamFrames;
        long beamRevision = Long.MIN_VALUE;
        float beamAmbient;
        BenchQuality beamQuality;
        int beamFrame;

        Section(BenchScene scene, int x, int z, AABB bounds) {
            this.scene = scene;
            this.x = x;
            this.z = z;
            this.bounds = bounds;
            int count = scene.room == null ? 0 : (scene.room.length() + 3) / 4;
            slices = new AABB[count];
            visibleSlices = new boolean[count];
            for (int i = 0; i < count; i++) {
                slices[i] = new AABB(bounds.minX, bounds.minY, z + i * 4,
                        bounds.maxX, bounds.maxY, Math.min(bounds.maxZ, z + i * 4 + 5));
            }
            beamColors = new int[scene.forms.size() * 4];
            beamFrames = new int[scene.forms.size()];
            waterColors = new int[scene.waterVertexCount];
            waterFrames = new int[scene.waterVertexCount];
        }
    }
    private BenchQuality quality;
    private boolean flashlight;
    private float ambientPower = 1;
    private CameraMode sensor = CameraMode.STANDARD;
    private KeyMapping flashlightKey;
    private KeyMapping presetKey;
    private Vec3 eye, beamEye;
    private float seconds;
    private RenderType waterShader;
    private long submittedNanos;
    private int measuredFrames;
    private int peakShadowRays;

    public void register() {
        quality = BenchQuality.load();
        FieldEquipment.graphicsPreset(quality.label());
        flashlightKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.waterbucket_liminal.flashlight", GLFW.GLFW_KEY_J, "key.categories.waterbucket_liminal"));
        presetKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.waterbucket_liminal.preset", GLFW.GLFW_KEY_K, "key.categories.waterbucket_liminal"));
        ClientPlayNetworking.registerGlobalReceiver(RoomView.TYPE,
                (view, context) -> context.client().execute(() -> {
                    floorSections = List.of();
                    renderedFloor = RoomView.EMPTY;
                    section = null;
                    scene = null;
                    roomView = view;
                    FieldEquipment.floorView(view);
                    BenchAtmosphere.room(view);
                }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            roomView = RoomView.EMPTY;
            FieldEquipment.floorView(RoomView.EMPTY);
            BenchAtmosphere.room(RoomView.EMPTY);
            clearScene();
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> FlashlightLight.chunkChanged(level, chunk.getPos()));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> FlashlightLight.chunkChanged(level, chunk.getPos()));
        WorldRenderEvents.START.register(this::prepareFlashlight);
        WorldRenderEvents.AFTER_ENTITIES.register(this::draw);
        ClientTickEvents.END_CLIENT_TICK.register(this::controls);
    }

    private void controls(Minecraft client) {
        officeSync.tick(client, roomView);
        if (client.level == null || !(client.level.dimension().equals(Benchmark.KEY)
                || client.level.dimension().equals(ComplexDimension.KEY))) {
            clearScene();
            roomView = RoomView.EMPTY;
            FieldEquipment.floorView(RoomView.EMPTY);
            BenchAtmosphere.room(RoomView.EMPTY);
            eye = null;
            flashlight = false;
            while (flashlightKey.consumeClick()) { }
            while (presetKey.consumeClick()) { }
            return;
        }
        if (client.screen != null || client.player == null) return;
        while (flashlightKey.consumeClick()) {
            if (client.level.dimension().equals(Benchmark.KEY)) flashlight = !flashlight;
        }
        while (presetKey.consumeClick()) {
            quality = quality.next();
            quality.save();
            FieldEquipment.graphicsPreset(quality.label());
            client.player.displayClientMessage(Component.literal("Liminal lighting · " + quality.label()), true);
        }
    }

    private void clearScene() {
        flashlightBlocks.clear();
        FlashlightLight.clear();
        section = null;
        scene = null;
        benchmarkSection = null;
        floorSections = List.of();
        renderedFloor = RoomView.EMPTY;
        visibleSections.clear();
    }

    private void cacheFloor(RoomView view) {
        // The commercial floor's physical block models provide all visible architecture.
        if (view.geometry() >= dev.waterbucket.liminal.generation.OfficeArchitecture.BASE_VERSION) {
            floorSections = List.of();
            renderedFloor = view;
            return;
        }
        var sections = new ArrayList<Section>();
        for (var room : view.rooms()) {
            int x = view.originX() + room.x(), z = view.originZ() + room.z();
            sections.add(new Section(new BenchScene(room), x, z,
                    new AABB(x, Pocket.BASE_Y, z, x + room.width(), Pocket.BASE_Y + room.height() + 1, z + room.length())));
        }
        var paths = PassageGeometry.footprint(view.rooms(), view.passages());
        var inside = new boolean[Architect.X_SIZE][Architect.Z_SIZE];
        // Keep native passage cells out of the room interiors. Both meshes still meet at the portal edge.
        for (var room : view.rooms()) {
            for (int x = room.x(); x < room.x() + room.width(); x++) {
                for (int z = room.z(); z < room.z() + room.length(); z++) {
                    paths[x][z] = false;
                    inside[x][z] = true;
                }
            }
        }
        for (int x = 0; x < Architect.X_SIZE; x += 16) for (int z = 0; z < Architect.Z_SIZE; z += 16) {
            var scene = new BenchScene(paths, inside, x, z, view.depth() >= 30 ? BenchScene.Material.CONCRETE : BenchScene.Material.PLASTER);
            if (scene.forms.isEmpty()) continue;
            int wx = view.originX() + x, wz = view.originZ() + z;
            sections.add(new Section(scene, wx, wz, new AABB(wx, Pocket.BASE_Y, wz, wx + 16, Pocket.BASE_Y + 4, wz + 16)));
        }
        floorSections = List.copyOf(sections);
        renderedFloor = view;
    }

    private void prepareFlashlight(WorldRenderContext context) {
        var status = Atmosphere.status();
        var client = Minecraft.getInstance();
        boolean benchmark = context.world().dimension().equals(Benchmark.KEY);
        Vec3 camera = context.camera().getPosition();
        boolean expedition = context.world().dimension().equals(ComplexDimension.KEY)
                && roomView.contains(camera.x, camera.z) && !status.dead() && status.depth() >= 0;
        sensor = expedition && Camcorder.viewfinder(client) && !FrameCapture.diagnosticFrame()
                ? status.cameraMode() : CameraMode.STANDARD;
        boolean infrared = sensor == CameraMode.INFRARED;
        FlashlightLight.begin(context.camera(), benchmark ? flashlight : expedition && (status.beam() || infrared),
                infrared, benchmark ? 100 : infrared ? status.cameraCharge() : status.charge());
    }

    private void draw(WorldRenderContext context) {
        if (context.consumers() == null) return;
        boolean benchmark = context.world().dimension().equals(Benchmark.KEY);
        Vec3 worldEye = context.camera().getPosition();
        if (benchmark) {
            if (FoundationLab.contains(worldEye.x, worldEye.y, worldEye.z)) {
                flashlightBlocks.prepare(context, false);
                flashlightBlocks.draw(context);
                return;
            }
            if (worldEye.x < -8 || worldEye.x > 25 || worldEye.z < -12 || worldEye.z > Benchmark.LENGTH+10) return;
            if (benchmarkSection == null) benchmarkSection = new Section(new BenchScene(), 0, 0, null);
        } else {
            if (!context.world().dimension().equals(ComplexDimension.KEY) || !roomView.contains(worldEye.x, worldEye.z)
                    || worldEye.y < Pocket.BASE_Y || worldEye.y > Pocket.BASE_Y + Architect.HEIGHT) return;
            if (renderedFloor != roomView) cacheFloor(roomView);
        }
        baseY = benchmark ? Benchmark.BASE : Pocket.BASE_Y;
        frame++;
        seconds = (System.nanoTime() % 240_000_000_000L) / 1_000_000_000f;
        var status = Atmosphere.status();
        var client = Minecraft.getInstance();
        ambientPower = !benchmark && status.mainsOffline() ? Atmosphere.settings().unpoweredAmbient()
                : !benchmark && status.ballastFault()
                ? (Math.floorMod(context.world().getGameTime(), 13) < 3 ? .57f : .38f) : 1;
        long started = System.nanoTime();
        visibleSections.clear();
        if (benchmark) {
            visibleSections.add(benchmarkSection);
        } else {
            var frustum = context.frustum();
            double range = switch (quality) {
                case MINIMAL -> 34;
                case LOW -> 40;
                case MEDIUM, HIGH -> 48;
            };
            for (var candidate : floorSections) {
                var bounds = candidate.bounds;
                double dx = Math.max(0, Math.max(bounds.minX - worldEye.x, worldEye.x - bounds.maxX));
                double dz = Math.max(0, Math.max(bounds.minZ - worldEye.z, worldEye.z - bounds.maxZ));
                if (dx * dx + dz * dz <= range * range && (frustum == null || frustum.isVisible(bounds))) {
                    visibleSections.add(candidate);
                }
            }
        }
        flashlightBlocks.prepare(context, !benchmark && roomView.geometry() >=
                dev.waterbucket.liminal.generation.OfficeArchitecture.BASE_VERSION);
        // Share one vertex buffer across all visible rooms for each render layer.
        for (var candidate : visibleSections) drawSection(context, candidate, worldEye, Pass.OPAQUE);
        if (quality != BenchQuality.MINIMAL) {
            for (var candidate : visibleSections) {
                if (candidate.scene.opaqueCount < candidate.scene.forms.size()) {
                    drawSection(context, candidate, worldEye, Pass.HALO);
                }
            }
        }
        for (var candidate : visibleSections) {
            boolean polish = candidate.scene.room != null && candidate.scene.room.family() == NativeRoom.Family.TUNNEL;
            if (!candidate.scene.water.isEmpty() && (!polish || quality != BenchQuality.MINIMAL)
                    && (benchmark || context.camera().getFluidInCamera() != net.minecraft.world.level.material.FogType.WATER)) {
                drawSection(context, candidate, worldEye, Pass.WATER);
            }
        }
        flashlightBlocks.draw(context);
        visibleSections.clear();
        if (Boolean.getBoolean("waterbucket_liminal.benchmark_tour")
                || Boolean.getBoolean("waterbucket_liminal.procedural_tour")
                || Boolean.getBoolean("waterbucket_liminal.flashlight_optics_tour")) {
            submittedNanos += System.nanoTime() - started;
            peakShadowRays = Math.max(peakShadowRays, FlashlightLight.surfaceRays());
            if (++measuredFrames == 90) {
                org.slf4j.LoggerFactory.getLogger("waterbucket_liminal").info(
                        "Liminal {} CPU mesh submission averaged {} ms across {} frames, peak shadow samples {}",
                        quality, Math.round(submittedNanos / 90_000.0) / 1000.0, measuredFrames, peakShadowRays);
                measuredFrames = 0;
                peakShadowRays = 0;
                submittedNanos = 0;
            }
        }
    }

    private void drawSection(WorldRenderContext context, Section current, Vec3 worldEye, Pass pass) {
        section = current;
        scene = current.scene;
        eye = worldEye.subtract(current.x, 0, current.z);
        beamEye = FlashlightLight.active() ? FlashlightLight.eye().subtract(current.x, 0, current.z) : eye;
        if (pass == Pass.OPAQUE) {
            var frustum = context.frustum();
            for (int i = 0; i < current.slices.length; i++) {
                current.visibleSlices[i] = frustum == null || frustum.isVisible(current.slices[i]);
            }
        }
        if (FlashlightLight.active() && (section.beamRevision != FlashlightLight.beamRevision()
                || section.beamAmbient != ambientPower || section.beamQuality != quality)) {
            section.beamRevision = FlashlightLight.beamRevision();
            section.beamAmbient = ambientPower;
            section.beamQuality = quality;
            section.beamFrame++;
        }
        var pose = context.matrixStack();
        pose.pushPose();
        pose.translate(-eye.x, baseY-eye.y, -eye.z);
        try {
            if (pass == Pass.WATER) {
                waterShader = quality.ordinal() >= BenchQuality.MEDIUM.ordinal() && !context.advancedTranslucency()
                        ? waterPass.shaderLayer(scene.procedural) : null;
                boolean polish = scene.room != null && scene.room.family() == NativeRoom.Family.TUNNEL;
                for (var quad : scene.water) {
                    if (visible(quad, 29) && (!polish || Math.abs(quad.a().z() - eye.z) < 22)) {
                        emitWater(context, quad);
                    }
                }
                return;
            }
            int start = pass == Pass.OPAQUE ? 0 : scene.opaqueCount;
            int end = pass == Pass.OPAQUE ? scene.opaqueCount : scene.forms.size();
            int[] base = section.baked.computeIfAbsent(quality, ignored -> bake(1));
            if (FlashlightLight.active() && ambientPower != 1) {
                base = section.ambientColors.computeIfAbsent(new Ambient(quality, ambientPower), key -> bake(key.power()));
            }
            for (int i = start; i < end; i++) {
                var quad = scene.forms.get(i);
                if (!visible(quad, 32)) continue;
                emitSolid(context, quad, base, i);
            }
        } finally {
            pose.popPose();
        }
    }

    private boolean visible(BenchScene.Quad quad, int range) {
        if (!scene.procedural) return Math.abs(quad.a().z() - eye.z) <= range;
        if (section.visibleSlices.length == 0) return true;
        int i = Math.clamp((int) quad.a().z() / 4, 0, section.visibleSlices.length - 1);
        return section.visibleSlices[i];
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "textures/block/" + name + ".png");
    }

    private int[] bake(float ambient) {
        int[] colors = new int[scene.forms.size()*4];
        int offset = 0;
        for (var quad : scene.forms) {
            colors[offset++] = color(quad,quad.a(),false,ambient,0);
            colors[offset++] = color(quad,quad.b(),false,ambient,0);
            colors[offset++] = color(quad,quad.c(),false,ambient,0);
            colors[offset++] = color(quad,quad.d(),false,ambient,0);
        }
        return colors;
    }

    private void emitWater(WorldRenderContext context, BenchScene.Quad quad) {
        var buffer = context.consumers().getBuffer(waterShader == null ? waterFallback : waterShader);
        var pose = context.matrixStack().last();
        vertex(buffer, pose, quad, quad.a(), 0, 1, true, null, 0);
        vertex(buffer, pose, quad, quad.b(), 0, 0, true, null, 0);
        vertex(buffer, pose, quad, quad.c(), 1, 0, true, null, 0);
        vertex(buffer, pose, quad, quad.d(), 1, 1, true, null, 0);
    }

    private void emitSolid(WorldRenderContext context, BenchScene.Quad quad, int[] base, int index) {
        var buffer = context.consumers().getBuffer(quad.material().usesAtlas() ? architecture : halo);
        var pose = context.matrixStack().last();
        int offset = index * 4;
        if (!FlashlightLight.active()) {
            vertex(buffer, pose, quad, quad.a(), 0, 1, false, base, offset);
            vertex(buffer, pose, quad, quad.b(), 0, 0, false, base, offset + 1);
            vertex(buffer, pose, quad, quad.c(), 1, 0, false, base, offset + 2);
            vertex(buffer, pose, quad, quad.d(), 1, 1, false, base, offset + 3);
            return;
        }
        int[] colors = base;
        if (mayReceiveBeam(quad)) {
            if (FlashlightLight.visibleBeam() && quad.material().usesAtlas() && quad.radius() > .35
                    && flashlightBlocks.refine(quad.centerX() - beamEye.x, quad.centerY() + baseY - beamEye.y,
                    quad.centerZ() - beamEye.z, quad.radius())) {
                emitRefined(buffer, pose, quad, index);
                return;
            }
            colors = section.beamColors;
            if (section.beamFrames[index] != section.beamFrame) {
                colors[offset] = color(quad, quad.a(), false, ambientPower);
                colors[offset + 1] = color(quad, quad.b(), false, ambientPower);
                colors[offset + 2] = color(quad, quad.c(), false, ambientPower);
                colors[offset + 3] = color(quad, quad.d(), false, ambientPower);
                if (!FlashlightLight.raysLimited()) section.beamFrames[index] = section.beamFrame;
            }
        }
        litVertex(buffer, pose, quad, quad.a(), 0, 1, false, colors[offset]);
        litVertex(buffer, pose, quad, quad.b(), 0, 0, false, colors[offset + 1]);
        litVertex(buffer, pose, quad, quad.c(), 1, 0, false, colors[offset + 2]);
        litVertex(buffer, pose, quad, quad.d(), 1, 1, false, colors[offset + 3]);
    }

    private boolean mayReceiveBeam(BenchScene.Quad quad) {
        var material = quad.material();
        return material != BenchScene.Material.LAMP && material != BenchScene.Material.HALO
                && FlashlightLight.inBeam(quad.centerX() - beamEye.x, quad.centerY() + baseY - beamEye.y,
                quad.centerZ() - beamEye.z, quad.radius());
    }

    private void emitRefined(VertexConsumer out, com.mojang.blaze3d.vertex.PoseStack.Pose pose, BenchScene.Quad quad, int index) {
        var grid = section.refined.get(index);
        if (grid == null) {
            // Keep recently used subdivision points without retaining a grid for the entire floor.
            if (section.refined.size() >= 512) section.refined.clear();
            grid = new BeamQuad();
            for (int u = 0; u <= SHADOW_GRID; u++) for (int v = 0; v <= SHADOW_GRID; v++) {
                int i = u * GRID_SIDE + v;
                grid.points[i] = interpolate(quad, u / (float) SHADOW_GRID, v / (float) SHADOW_GRID);
                grid.targets[i] = worldPoint(grid.points[i]);
            }
            section.refined.put(index, grid);
        }
        if (grid.revision != section.beamFrame) {
            double a = FlashlightLight.surfaceEnergy(worldPoint(quad.a()));
            double b = FlashlightLight.surfaceEnergy(worldPoint(quad.b()));
            double c = FlashlightLight.surfaceEnergy(worldPoint(quad.c()));
            double d = FlashlightLight.surfaceEnergy(worldPoint(quad.d()));
            for (int u = 0; u <= SHADOW_GRID; u++) for (int v = 0; v <= SHADOW_GRID; v++) {
                float horizontal = u / (float) SHADOW_GRID, vertical = v / (float) SHADOW_GRID;
                int i = u * GRID_SIDE + v;
                // Keep the original beam interpolation on the edges shared with unsplit quads.
                double energy = Mth.lerp(vertical, Mth.lerp(horizontal, b, c), Mth.lerp(horizontal, a, d));
                double strength = energy > 0 ? energy * FlashlightLight.detailedVisibility(grid.targets[i]) : 0;
                grid.colors[i] = color(quad, grid.points[i], false, ambientPower, strength);
            }
            if (!FlashlightLight.raysLimited()) grid.revision = section.beamFrame;
        }
        for (int u = 0; u < SHADOW_GRID; u++) for (int v = 0; v < SHADOW_GRID; v++) {
            float u0 = u / (float) SHADOW_GRID, u1 = (u + 1) / (float) SHADOW_GRID;
            float v0 = v / (float) SHADOW_GRID, v1 = (v + 1) / (float) SHADOW_GRID;
            int b = u * GRID_SIDE + v, a = b + 1, c = b + GRID_SIDE, d = c + 1;
            litVertex(out, pose, quad, grid.points[a], u0, v1, false, grid.colors[a]);
            litVertex(out, pose, quad, grid.points[b], u0, v0, false, grid.colors[b]);
            litVertex(out, pose, quad, grid.points[c], u1, v0, false, grid.colors[c]);
            litVertex(out, pose, quad, grid.points[d], u1, v1, false, grid.colors[d]);
        }
    }

    private Vec3 worldPoint(BenchScene.Point point) {
        return new Vec3(point.x() + section.x, point.y() + baseY, point.z() + section.z);
    }

    private static BenchScene.Point interpolate(BenchScene.Quad quad, float u, float v) {
        var a = quad.a();
        var b = quad.b();
        var c = quad.c();
        var d = quad.d();
        float wa = (1 - u) * v, wb = (1 - u) * (1 - v), wc = u * (1 - v), wd = u * v;
        return new BenchScene.Point(wa * a.x() + wb * b.x() + wc * c.x() + wd * d.x(),
                wa * a.y() + wb * b.y() + wc * c.y() + wd * d.y(),
                wa * a.z() + wb * b.z() + wc * c.z() + wd * d.z(), -1);
    }

    private void vertex(VertexConsumer out, com.mojang.blaze3d.vertex.PoseStack.Pose pose, BenchScene.Quad quad,
                        BenchScene.Point point, float u,float v,boolean water, int[] colors, int index) {
        int argb = colors == null ? vertexColor(quad,point,water) : colors[index];
        var material = quad.material();
        if (colors != null && ambientPower < 1) {
            float scale = material == BenchScene.Material.LAMP || material == BenchScene.Material.HALO
                    ? ambientPower * .65f : ambientPower;
            argb = (argb & 0xff000000) | (int) (((argb >>> 16) & 255) * scale) << 16
                    | (int) (((argb >>> 8) & 255) * scale) << 8 | (int) ((argb & 255) * scale);
        }
        litVertex(out, pose, quad, point, u, v, water, argb);
    }

    private void litVertex(VertexConsumer out, com.mojang.blaze3d.vertex.PoseStack.Pose pose, BenchScene.Quad quad,
                           BenchScene.Point point, float u, float v, boolean water, int argb) {
        var material = quad.material();
        if (sensor != CameraMode.STANDARD) {
            int r = (argb >>> 16) & 255;
            int g = (argb >>> 8) & 255;
            int b = argb & 255;
            int luminance = (r * 3 + g * 6 + b) / 10;
            int grain = (Float.floatToIntBits(point.x() + point.z() * 17.37f) ^ (frame * 73)) & 7;
            if (sensor == CameraMode.INFRARED) {
                int value = Math.min(255, luminance * 5 / 4 + grain - 3);
                value = Math.max(0, value);
                argb = (argb & 0xff000000) | (value * 2 / 9) << 16 | value << 8 | value * 3 / 8;
            } else if (sensor == CameraMode.THERMAL) {
                int value = Math.max(0, luminance / 4 + grain - 4) / 6 * 6;
                argb = (argb & 0xff000000) | (value / 3) << 16 | (value * 3 / 4) << 8 | (value + 24);
            } else {
                int gain = luminance * (255 - luminance) / 420;
                int noise = luminance < 55 ? grain - 3 : 0;
                argb = (argb & 0xff000000) | Math.clamp(r + gain + noise, 0, 255) << 16
                        | Math.clamp(g + gain + noise, 0, 255) << 8 | Math.clamp(b + gain + noise, 0, 255);
            }
        }
        if (material.usesAtlas()) {
            u = material.atlasU(quad.uMin() + (quad.uMax() - quad.uMin()) * u);
            v = material.atlasV(v);
        } else if (water && waterShader != null) {
            u = point.x();
            v = point.z() + (scene.procedural ? 128 : 0);
        }
        out.addVertex(pose,point.x(),point.y(),point.z()).setColor(argb)
                .setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose,0,1,0);
    }

    private int vertexColor(BenchScene.Quad quad, BenchScene.Point point, boolean water) {
        if (!water) return color(quad,point,false,ambientPower);
        int index = point.waterIndex();
        if (section.waterFrames[index] != frame) {
            section.waterFrames[index] = frame;
            section.waterColors[index] = color(quad,point,true,ambientPower);
        }
        return section.waterColors[index];
    }

    private int color(BenchScene.Quad quad, BenchScene.Point point, boolean water, float ambient) {
        return color(quad, point, water, ambient, -1);
    }

    private int color(BenchScene.Quad quad, BenchScene.Point point, boolean water, float ambient, double refinedStrength) {
        var mat = quad.material();
        float x=point.x(), y=point.y(), z=point.z();
        boolean pool = !scene.procedural ? z >= 27 && z < 49 : scene.room != null && scene.room.family() == NativeRoom.Family.POOL;
        boolean stair = !scene.procedural ? z >= 49 && z < Benchmark.OFFICE : scene.room != null && scene.room.family() == NativeRoom.Family.STAIR;
        float r=pool?.20f:stair?.27f:.43f, g=pool?.34f:stair?.22f:.44f, b=pool?.34f:stair?.40f:.43f;
        float specular = 0;
        float dx=(float)(eye.x-x), dy=(float)(eye.y-y-baseY), dz=(float)(eye.z-z);
        float distance = water ? (float)Math.sqrt(dx*dx+dy*dy+dz*dz) : 0;
        float fresnel = water ? 1-Math.min(1,Math.abs(dy)/Math.max(.01f,distance)) : 0;
        var nearby = scene.nearby[Math.clamp((int)z, 0, scene.nearby.length - 1)];
        float waveX = water ? .071f*(float)Math.sin(z*13+x*5-seconds*1.8f) : 0;
        float waveZ = water ? .041f*(float)Math.sin(x*12-z*8+seconds*2.1f) : 0;
        if (quality != BenchQuality.MINIMAL) {
            for (var lamp : nearby) {
                float lz=lamp.z()-z;
                if (Math.abs(lz)>=lamp.radius() || !scene.procedural && zone(lamp.z()) != zone(z-.001f)) continue;
                float lx=lamp.x()-x, ly=lamp.y()-y;
                if (!scene.procedural && (lamp.z() < 25) != (z < 25) && x+lx*(25-z)/lz < 2.6f) continue;
                float radius = lamp.radius();
                float weight = Math.max(0,1-(lx*lx+ly*ly+lz*lz)/(radius*radius));
                weight *= weight * lamp.strength();
                if (mat == BenchScene.Material.CONCRETE && y > lamp.y()) weight *= .33f;
                if (water && dy>.06f && ly>.04f && quality.ordinal()>=BenchQuality.LOW.ordinal()
                        && (scene.procedural || waterShader == null || z >= 27)) {
                    float hitX = x + (-dx/dy+waveX*2)*ly;
                    float hitZ = z + (-dz/dy+waveZ*2)*ly;
                    float spread = switch (quality) {
                        case LOW -> .24f;
                        case HIGH -> .12f;
                        default -> .18f;
                    };
                    float reflection = smooth(1-(Math.abs(hitX-lamp.x())-lamp.halfWidth()*1.6f)/spread)
                            * smooth(1-(Math.abs(hitZ-lamp.z())-.7f)/.24f)
                            * (.76f+.48f*fresnel);
                    specular = Math.max(specular,reflection);
                    weight = weight*.22f+reflection;
                }
                r += weight*lamp.r();
                g += weight*lamp.g();
                b += weight*lamp.b();
            }
        }
        if (!scene.procedural && water && pool && dy > .06f && Math.abs(dz) > .05f && quality.ordinal() >= BenchQuality.MEDIUM.ordinal()) {
            float row = dz < 0 ? 4 * ((float)Math.floor(z / 4) + 1) : 4 * (float)Math.floor(z / 4);
            float travel = (row-z)/-dz;
            float mirroredHeight = y+dy*travel;
            float mirroredX = x+(-dx+waveX*dy*1.2f)*travel;
            if (row >= 28 && row <= 48 && mirroredX >= 0 && mirroredX <= 15 && travel < 3) {
                float local = (mirroredX%5-2.5f)/2.36f;
                float vault = 1.5f + 2.45f*(float)Math.sqrt(Math.max(0,1-local*local));
                float archEdge = 1-smooth(Math.abs(vault-mirroredHeight)/.6f);
                float pier = smooth((Math.abs(local)-.82f)/.18f) * (1-smooth((mirroredHeight-1.5f)/.35f));
                float glint = Math.max(archEdge,pier)*(.2f+.31f*fresnel);
                r += glint*.21f;
                g += glint*.64f;
                b += glint*.59f;
                specular = Math.max(specular,glint*.85f);
            }
        }
        boolean fixture = mat == BenchScene.Material.LAMP || mat == BenchScene.Material.HALO;
        if (fixture) {
            for (var lamp : nearby) {
                if (Math.abs(lamp.z()-z)<.94f && Math.abs(lamp.x()-x)<lamp.halfWidth()+.25f && Math.abs(lamp.y()-y)<.1f) {
                    r=.63f+lamp.r()*.37f; g=.55f+lamp.g()*.45f; b=.61f+lamp.b()*.39f;
                    break;
                }
            }
        }
        float dimming = fixture && ambient < 1 ? ambient * .65f : ambient;
        r *= dimming;
        g *= dimming;
        b *= dimming;
        if (!fixture && FlashlightLight.active()) {
            double strength = refinedStrength >= 0 ? refinedStrength : FlashlightLight.surface(worldPoint(point));
            if (strength > 0) {
                float shine = switch (mat) {
                    case RAIL -> .24f;
                    case CERAMIC -> .13f;
                    case WATER -> .22f;
                    default -> 0;
                };
                // Near-specular return from the camera-mounted light on polished surfaces.
                double normalDistance = Math.max(Math.abs(dx), Math.abs(dy));
                if (Math.abs(quad.a().y() - quad.c().y()) < .001) normalDistance = Math.abs(dy);
                else if (Math.abs(quad.a().x() - quad.c().x()) < .001) normalDistance = Math.abs(dx);
                else if (Math.abs(quad.a().z() - quad.c().z()) < .001) normalDistance = Math.abs(dz);
                double incidence = normalDistance / Math.max(.01, Math.sqrt(dx * dx + dy * dy + dz * dz));
                double reflected = strength * shine * Math.pow(Math.min(1, incidence), 9);
                r += strength + reflected;
                g += strength * .94 + reflected;
                b += strength * .79 + reflected;
            }
        }
        float floor = !scene.procedural ? (float) Benchmark.floor(z+.001) : 1;
        float depth=Math.max(0,y-floor);
        boolean polish = scene.room != null && scene.room.family() == NativeRoom.Family.TUNNEL;
        int alpha = water ? polish ? Math.round((22 + fresnel*22 + specular*152) * smooth((22 - Math.abs(dz)) / 5))
                : Math.round(82 + Math.min(60, depth*62) + fresnel*25 + specular*76)
                : mat == BenchScene.Material.HALO ? (quality == BenchQuality.LOW ? 40 : 78) : 255;
        float shade=quad.shade();
        if (!water && mat != BenchScene.Material.LAMP && quality.ordinal() >= BenchQuality.MEDIUM.ordinal()) {
            float left = !scene.procedural ? (float) Benchmark.left(z) : 0;
            float width = !scene.procedural ? (float) Benchmark.width(z) : scene.room == null ? 16 : scene.room.width();
            float ceiling = !scene.procedural ? (float) Benchmark.ceiling(z) : scene.room == null ? 4 : scene.room.height() + 1;
            float wall = Math.min(x-left, left+width-x);
            float edge = Math.min(Math.abs(y-floor), Math.abs(y-ceiling));
            float contact = (1-smooth(wall/.62f)) * (1-smooth(edge/.62f));
            shade *= 1-contact*(quality == BenchQuality.HIGH ? .23f : .16f);
        }
        return (Math.min(water ? 245 : 255, alpha) << 24) | channel(r*mat.r*shade) << 16
                | channel(g*mat.g*shade) << 8 | channel(b*mat.b*shade);
    }

    private static int zone(float z) { return z<27?0:z<49?1:z<Benchmark.OFFICE?2:3; }
    private static float smooth(float x) { float t=Math.clamp(x,0,1); return t*t*(3-2*t); }
    private static int channel(float light) { return Math.round(255*Math.clamp(light,0,1)); }
}
