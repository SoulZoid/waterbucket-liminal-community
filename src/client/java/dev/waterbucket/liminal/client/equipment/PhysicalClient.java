package dev.waterbucket.liminal.client.equipment;

import dev.waterbucket.liminal.network.KitMessage;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class PhysicalClient {
    private static final Map<Integer, KitMessage.View> views = new HashMap<>();

    private PhysicalClient() {}

    static void register() {
        PhysicalEquipmentLayer.register();
        HandlingAnimation.register();
        ClientPlayNetworking.registerGlobalReceiver(KitMessage.Hurt.TYPE, (hurt, context) -> {
            if (context.player().getId() == hurt.entity()) CarryCamera.damageReceived(context.client());
        });
        ClientPlayNetworking.registerGlobalReceiver(KitMessage.View.TYPE, (view, context) -> {
            if (view.revision() == 0) {
                views.remove(view.entity());
                HandlingAnimation.forget(view.entity());
            } else {
                var previous = views.put(view.entity(), view);
                if (previous != null && previous.revision() != view.revision()) {
                    HandlingAnimation.finish(view.entity());
                }
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            views.clear();
            HandlingAnimation.reset();
        });
        var pickup = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.waterbucket_liminal.pickup",
                GLFW.GLFW_KEY_G, "key.categories.waterbucket_liminal"));
        var offhand = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.waterbucket_liminal.offhand",
                GLFW.GLFW_KEY_V, "key.categories.waterbucket_liminal"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (pickup.consumeClick()) if (client.screen == null) move(-1, -1);
            while (offhand.consumeClick()) if (client.screen == null) move(1, -2);
        });
    }

    static KitMessage.View view(int entity) { return views.get(entity); }

    public static int[] slots(int entity) {
        var view = views.get(entity);
        return view == null ? null : view.slots();
    }

    public static void move(int from, int to) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var view = views.get(player.getId());
        if (view == null || view.ids() == null || from < -1 || from >= 10) return;
        UUID item = from < 0 ? new UUID(0, 0) : view.ids()[from];
        if (item != null) ClientPlayNetworking.send(new KitMessage.Move(view.revision(), item, from, to));
    }
}
