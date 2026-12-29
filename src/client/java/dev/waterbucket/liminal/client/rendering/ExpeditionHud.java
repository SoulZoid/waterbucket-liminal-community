package dev.waterbucket.liminal.client.rendering;

import dev.waterbucket.liminal.client.equipment.Camcorder;
import dev.waterbucket.liminal.client.equipment.ViewmodelLab;
import dev.waterbucket.liminal.network.ExpeditionStatus;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.IdentifiedLayer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

public final class ExpeditionHud {
    private static final ResourceLocation FIELD = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "expedition");
    private static final ResourceLocation VIGNETTE = ResourceLocation.fromNamespaceAndPath(
            "waterbucket_liminal", "textures/gui/vignette.png");
    public void register() {
        ClientPlayNetworking.registerGlobalReceiver(ExpeditionStatus.TYPE, (payload, context) ->
                context.client().execute(() -> Atmosphere.update(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            Atmosphere.update(ExpeditionStatus.WAITING);
        });
        HudLayerRegistrationCallback.EVENT.register(drawer -> {
            for (var layer : List.of(IdentifiedLayer.HOTBAR_AND_BARS, IdentifiedLayer.EXPERIENCE_LEVEL,
                    IdentifiedLayer.CROSSHAIR, IdentifiedLayer.STATUS_EFFECTS)) {
                drawer.replaceLayer(layer, old -> IdentifiedLayer.of(layer, (graphics, tick) -> {
                    if (!Atmosphere.inComplex() && ViewmodelLab.sample() == null) old.render(graphics, tick);
                }));
            }
            drawer.attachLayerAfter(IdentifiedLayer.MISC_OVERLAYS, FIELD, this::draw);
        });
    }

    private void draw(GuiGraphics graphics, DeltaTracker tick) {
        if (!Atmosphere.inComplex()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        if (Atmosphere.settings().vignette()) {
            int tint = Atmosphere.vignetteOpacity() << 24 | 0xffffff;
            graphics.blit(RenderType::guiTextured, VIGNETTE, 0, 0, 0, 0,
                    width, height, 128, 128, 128, 128, tint);
        }
        if (!client.options.hideGui && client.screen == null && Camcorder.viewfinder(client)) {
            Camcorder.draw(graphics, client);
        }
    }
}
