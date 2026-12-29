package dev.waterbucket.liminal.survival;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Render stacks for the kit. Expedition ownership is tracked separately by the server. */
public final class EquipmentModels {
    private static final ItemStack[] MODELS = new ItemStack[6];

    private EquipmentModels() {}

    public static final boolean RADIO_PREVIEW = EquipmentModels.class.getResource(
            "/assets/waterbucket_liminal/items/field_radio.json") != null;

    public static void register() {
        MODELS[0] = register("field_flashlight").getDefaultInstance();
        MODELS[1] = register("field_camera").getDefaultInstance();
        MODELS[2] = register("field_dressing").getDefaultInstance();
        MODELS[3] = register("field_cell").getDefaultInstance();
        MODELS[4] = register("field_backpack").getDefaultInstance();
        MODELS[5] = RADIO_PREVIEW ? register("field_radio").getDefaultInstance() : ItemStack.EMPTY;
    }

    private static Item register(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", name);
        var key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
    }

    public static boolean isEquipment(ItemStack stack) {
        for (var model : MODELS) if (model != null && stack.is(model.getItem())) return true;
        return false;
    }

    public static ItemStack cell() { return MODELS[3]; }

    /** Shared render-only templates. Copy before assigning components or spawning drops. */
    public static ItemStack physical(int type) {
        return type >= 0 && type < MODELS.length ? MODELS[type] : ItemStack.EMPTY;
    }

    public static ItemStack stack(int slot, int aid) {
        return slot == 2 && aid == 0 ? ItemStack.EMPTY : MODELS[slot];
    }
}
