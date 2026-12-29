package dev.waterbucket.liminal.client.benchmark;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.LoggerFactory;

final class WaterPass implements SimpleSynchronousResourceReloadListener {
    private static final ResourceLocation PROGRAM = id("core/benchmark_water");
    private static final RenderPipeline BENCHMARK = pipeline("benchmark_water", false);
    private static final RenderPipeline EXPEDITION = pipeline("expedition_water", true);
    private final boolean[] checked = new boolean[2];
    private final RenderType[] layers = new RenderType[2];

    private static RenderPipeline pipeline(String name, boolean depthWrite) {
        return RenderPipeline.builder(RenderPipelines.MATRICES_COLOR_FOG_SNIPPET)
                .withLocation(id("pipeline/" + name))
                .withVertexShader(PROGRAM).withFragmentShader(PROGRAM)
                .withUniform("GameTime", UniformType.FLOAT)
                .withVertexFormat(DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS)
                .withBlend(BlendFunction.TRANSLUCENT).withDepthWrite(depthWrite).withCull(false).build();
    }

    WaterPass() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(this);
    }

    RenderType shaderLayer(boolean expedition) {
        int index = expedition ? 1 : 0;
        if (checked[index]) return layers[index];
        checked[index] = true;
        var pipeline = expedition ? EXPEDITION : BENCHMARK;
        var name = expedition ? "expedition" : "benchmark";
        var logger = LoggerFactory.getLogger("waterbucket_liminal");
        try {
            var shaders = Minecraft.getInstance().getShaderManager();
            if (RenderSystem.getDevice().precompilePipeline(pipeline, shaders::getShader).isValid()) {
                layers[index] = RenderType.create("liminal_" + name + "_water", 262144, false, true, pipeline,
                        RenderType.CompositeState.builder().createCompositeState(false));
                logger.info("{} water shader linked", name);
            } else {
                logger.warn("{} water shader unavailable, using the compatibility pass", name);
            }
        } catch (RuntimeException failure) {
            logger.warn("{} water shader unavailable, using the compatibility pass", name, failure);
        }
        return layers[index];
    }

    @Override public ResourceLocation getFabricId() { return id("benchmark_water"); }

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        java.util.Arrays.fill(checked, false);
        java.util.Arrays.fill(layers, null);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", path);
    }
}
