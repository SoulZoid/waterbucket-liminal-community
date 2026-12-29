package dev.waterbucket.liminal.client;

import dev.waterbucket.liminal.client.audio.AcousticPlayback;
import dev.waterbucket.liminal.client.benchmark.BenchRenderer;
import dev.waterbucket.liminal.client.rendering.ExpeditionHud;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.client.rendering.StalkerRenderer;
import dev.waterbucket.liminal.dimension.LiminalBlocks;
import dev.waterbucket.liminal.client.equipment.FieldEquipment;
import dev.waterbucket.liminal.client.equipment.CarryCamera;
import dev.waterbucket.liminal.client.equipment.CarryProjection;
import dev.waterbucket.liminal.client.equipment.HandlingAnimation;
import dev.waterbucket.liminal.client.equipment.PhysicalEquipmentLayer;
import dev.waterbucket.liminal.client.equipment.PhysicalScreen;
import dev.waterbucket.liminal.server.Stalker;
import dev.waterbucket.liminal.generation.Surface;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.RenderType;

public final class LiminalClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Stalker.TYPE, StalkerRenderer::new);
        Atmosphere.load();
        dev.waterbucket.liminal.client.foundation.FoundationModels.register();
        new BenchRenderer().register();
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(),
                LiminalBlocks.state(Surface.GLASS_PARTITION).getBlock(),
                LiminalBlocks.state(Surface.WATER_COOLER).getBlock(),
                LiminalBlocks.state(Surface.FLUORESCENT).getBlock(),
                LiminalBlocks.state(Surface.FLUORESCENT_COLD).getBlock(),
                LiminalBlocks.state(Surface.LEAK_HEAD).getBlock(),
                LiminalBlocks.state(Surface.LEAK_TAIL).getBlock());
        new ExpeditionHud().register();
        FieldEquipment.register();
        CarryCamera.register();
        CarryProjection.setAlpha(CarryCamera::indicatorAlpha);
        PhysicalEquipmentLayer.setProjection(CarryProjection::capture);
        PhysicalScreen.setSelectionEffects(HandlingAnimation::select, HandlingAnimation::clearSelection);
        new AcousticPlayback().register();
        dev.waterbucket.liminal.client.audio.FreightRide.register();
    }
}
