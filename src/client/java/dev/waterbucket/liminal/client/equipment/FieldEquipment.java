package dev.waterbucket.liminal.client.equipment;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.waterbucket.liminal.client.capture.FrameCapture;
import dev.waterbucket.liminal.client.rendering.Atmosphere;
import dev.waterbucket.liminal.interaction.FieldTarget;
import dev.waterbucket.liminal.network.SupplyAction;
import dev.waterbucket.liminal.network.RoomView;
import dev.waterbucket.liminal.network.FieldAppearance;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.player.AbstractClientPlayer;
import dev.waterbucket.liminal.network.SupplyAction.Mode;
import dev.waterbucket.liminal.survival.CameraMode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import dev.waterbucket.liminal.network.KitMessage;
import dev.waterbucket.liminal.survival.PhysicalKit;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class FieldEquipment {
    private static final Map<Integer, Integer> remoteSlots = new HashMap<>();
    private static RoomView floorView = RoomView.EMPTY;
    private static String graphicsPreset = "";
    private static final Gson JSON = new Gson();
    private static final Mode[] SELECTION = {Mode.EQUIP_LIGHT, Mode.EQUIP_CAMERA, Mode.EQUIP_DRESSING};

    private static KeyMapping maintenanceKey;
    private static KeyMapping inspectKey;

    private FieldEquipment() {}

    public static void register() {
        CarryProjection.register();
        PhysicalClient.register();
        ClientPlayNetworking.registerGlobalReceiver(FieldAppearance.TYPE, (packet, context) ->
                context.client().execute(() -> {
                    if (packet.visibleSlot() < 0 || packet.visibleSlot() > 2) remoteSlots.remove(packet.entityId());
                    else remoteSlots.put(packet.entityId(), packet.visibleSlot());
                }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            remoteSlots.clear();
            primaryDown = false;
            Camcorder.reset();
        });
        maintenanceKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.waterbucket_liminal.maintenance", GLFW.GLFW_KEY_R, "key.categories.waterbucket_liminal"));
        inspectKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.waterbucket_liminal.inspect", GLFW.GLFW_KEY_I, "key.categories.waterbucket_liminal"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean maintenance = drain(maintenanceKey);
            boolean ready = active(client) && client.screen == null && client.isWindowActive()
                    && client.player.isAlive() && !client.player.isSpectator()
                    && !Atmosphere.status().dead() && !Atmosphere.status().liftArrival();
            if (ready) processInteractionKeys(client);
            pendingPrimary = false;
            pendingSecondary = false;
            if (primaryDown && (!ready || !client.options.keyUse.isDown())) releasePrimary();
            boolean newlyPressed = maintenance && !maintenanceDown;
            maintenanceDown = maintenanceKey.isDown();
            if (newlyPressed && ready) {
                if (Camcorder.viewfinder(client)) {
                    if (client.player.isCrouching()) send(Mode.CAMERA_MODE);
                    else Camcorder.toggleRecording(client);
                } else if (Atmosphere.status().selectedSlot() == 0) {
                    send(Mode.MAINTENANCE);
                } else if (Atmosphere.status().selectedSlot() == PhysicalKit.RADIO) {
                    PhysicalClient.move(0, KitMessage.RADIO_CELL);
                }
            }
            Camcorder.tick(client);
        });
    }

    private static boolean primaryDown;
    private static boolean pendingPrimary;
    private static boolean pendingSecondary;
    private static boolean maintenanceDown;

    private static boolean drain(KeyMapping key) {
        boolean pressed = false;
        while (key.consumeClick()) pressed = true;
        return pressed;
    }

    public static void interactionKeys(Minecraft client) {
        pendingPrimary |= drain(client.options.keyUse);
        pendingSecondary |= drain(client.options.keyAttack);
        if (drain(client.options.keyInventory)) {
            releasePrimary();
            client.setScreen(new PhysicalScreen());
        }
    }

    // The client player sends its movement and facing before the end of the tick.
    private static void processInteractionKeys(Minecraft client) {
        if (pendingPrimary && !primaryDown) {
            primaryDown = true;
            var target = target(client);
            if (target == null && Atmosphere.status().selectedSlot() == PhysicalKit.RADIO)
                PhysicalClient.move(0, KitMessage.RADIO_POWER);
            else send(new SupplyAction(Mode.PRIMARY_PRESS, FieldTarget.key(target)));
        }
        if (pendingSecondary && Atmosphere.status().selectedSlot() == 1) capture(client);
        if (pendingSecondary && Atmosphere.status().selectedSlot() == PhysicalKit.RADIO)
            PhysicalClient.move(0, KitMessage.RADIO_PULSE);
    }

    private static void releasePrimary() {
        if (!primaryDown) return;
        primaryDown = false;
        send(Mode.PRIMARY_RELEASE);
    }

    public static FieldTarget target(Minecraft client) {
        var status = Atmosphere.status();
        var cache = !status.cacheClaimed() && floorView.depth() == status.depth()
                && floorView.contains(client.player.getX(), client.player.getZ()) ? floorView.cache() : null;
        return FieldTarget.resolve(client.player, cache);
    }

    public static KeyMapping maintenanceKey() { return maintenanceKey; }

    public static int visibleSlot(AbstractClientPlayer player) {
        if (!Atmosphere.inComplex() || player.isSpectator()) return -1;
        if (player == Minecraft.getInstance().player) {
            var status = Atmosphere.status();
            return status.depth() < 0 || status.dead() || (status.selectedSlot() == 2 && status.aid() == 0)
                    ? -1 : status.selectedSlot();
        }
        return remoteSlots.getOrDefault(player.getId(), -1);
    }

    public static boolean inspecting(Minecraft client) {
        return client.screen == null && inspectKey != null && inspectKey.isDown();
    }

    public static boolean active(Minecraft client) {
        return client.player != null && Atmosphere.inComplex() && Atmosphere.status().depth() >= 0
                && !client.player.isCreative() && !client.player.isSpectator() && client.player.isAlive();
    }

    public static RoomView floorView() { return floorView; }

    public static void floorView(RoomView view) {
        if (view.depth() != floorView.depth() || !view.expedition().equals(floorView.expedition())) {
            releasePrimary();
            Camcorder.reset();
        }
        floorView = view;
    }

    public static void graphicsPreset(String preset) { graphicsPreset = preset; }

    public static void select(int slot) {
        send(SELECTION[slot]);
    }

    public static void send(Mode mode) {
        send(new SupplyAction(mode));
    }

    private static void send(SupplyAction action) {
        if (ClientPlayNetworking.canSend(SupplyAction.TYPE)) ClientPlayNetworking.send(action);
    }

    static Path directory(Minecraft client) {
        return client.gameDirectory.toPath().resolve("snapshots");
    }

    private static void capture(Minecraft client) {
        var player = client.player;
        var status = Atmosphere.status();
        if (player == null || client.level == null || status.depth() < 0) return;
        var metadata = new JsonObject();
        metadata.addProperty("captured_at", Instant.now().toString());
        metadata.addProperty("minecraft", SharedConstants.getCurrentVersion().getName());
        metadata.addProperty("mod_version", net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer("waterbucket_liminal").orElseThrow().getMetadata().getVersion().getFriendlyString());
        metadata.addProperty("depth", status.depth());
        boolean diagnostic = player.isCrouching();
        metadata.addProperty("mode", diagnostic ? "diagnostic" : status.cameraMode().name().toLowerCase(java.util.Locale.ROOT));
        metadata.addProperty("x", player.getX());
        metadata.addProperty("y", player.getY());
        metadata.addProperty("z", player.getZ());
        metadata.addProperty("yaw", player.getYRot());
        metadata.addProperty("pitch", player.getXRot());
        metadata.addProperty("ballast_fault", status.ballastFault());
        if (!floorView.contains(player.getX(), player.getZ())) return;
        metadata.addProperty("expedition", floorView.expedition().toString());
        metadata.addProperty("seed", Long.toString(floorView.seed()));
        metadata.addProperty("generation_version", floorView.geometry());
        metadata.addProperty("graphics_preset", graphicsPreset);
        if (diagnostic) {
            var hit = client.hitResult;
            if (hit instanceof net.minecraft.world.phys.BlockHitResult block
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                var pos = block.getBlockPos();
                var material = client.level.getBlockState(pos);
                metadata.addProperty("aimed_block", net.minecraft.core.registries.BuiltInRegistries.BLOCK
                        .getKey(material.getBlock()).toString());
                metadata.addProperty("aimed_block_x", pos.getX());
                metadata.addProperty("aimed_block_y", pos.getY());
                metadata.addProperty("aimed_block_z", pos.getZ());
                metadata.addProperty("light_emission", material.getLightEmission());
            }
        }
        double x = player.getX() - floorView.originX();
        double z = player.getZ() - floorView.originZ();
        for (int i = 0; i < floorView.rooms().size(); i++) {
            var room = floorView.rooms().get(i);
            if (x >= room.x() && x < room.x() + room.width() && z >= room.z() && z < room.z() + room.length()) {
                metadata.addProperty("room", i);
                metadata.addProperty("family", room.family().name());
                metadata.addProperty("room_detail", room.detail());
                break;
            }
        }
        var floor = directory(client).resolve("expedition-" + floorView.expedition())
                .resolve(String.format(java.util.Locale.ROOT, "floor-%03d", status.depth()));
        player.playSound(net.minecraft.sounds.SoundEvents.LEVER_CLICK, .35f, 1.5f);
        FrameCapture.photograph(floor, diagnostic, image -> {
            Util.ioPool().execute(() -> writeMetadata(client, image, metadata));
            player.displayClientMessage(Component.literal("Photograph saved · " + image.getFileName()), true);
        }, failure -> player.displayClientMessage(Component.translatable("screenshot.failure", failure.getMessage()), true));
    }

    private static void writeMetadata(Minecraft client, Path image, JsonObject metadata) {
        String name = image.getFileName().toString();
        try {
            Files.writeString(image.resolveSibling(name.substring(0, name.length() - 4) + ".json"),
                    JSON.toJson(metadata));
        } catch (IOException failure) {
            client.execute(() -> {
                if (client.player != null) client.player.displayClientMessage(
                        Component.literal("Photo saved. Diagnostic metadata could not be written."), true);
            });
        }
    }

}
