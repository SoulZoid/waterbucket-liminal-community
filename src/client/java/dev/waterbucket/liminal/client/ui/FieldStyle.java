package dev.waterbucket.liminal.client.ui;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class FieldStyle {
    public static final int INK = 0xffeee5d2;
    public static final int MUTED = 0xffb7baaa;
    public static final int BORDER = 0xff5b6253;
    public static final int PANEL = 0xf2191d1a;
    private static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "interface");

    private static final ResourceLocation DEVICE_FONT = ResourceLocation.fromNamespaceAndPath("waterbucket_liminal", "device");

    private FieldStyle() {}

    public static Component device(String value) {
        return Component.literal(value).withStyle(style -> style.withFont(DEVICE_FONT));
    }

    public static Component text(String value) {
        return Component.literal(value).withStyle(style -> style.withFont(FONT));
    }
}
