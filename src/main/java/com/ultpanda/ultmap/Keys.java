package com.ultpanda.ultmap;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * Key bindings. All of them can be changed in Options > Controls > Key Binds > UltMap.
 * IN_GAME means they only fire while playing, never while typing in chat or a menu.
 */
public final class Keys {
    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(UltMap.id("main"));

    /**
     * The SAO pack already uses Y (cat transform), Z (lantern flare), B (soul art) and middle mouse (party ping),
     * so with saomod loaded the defaults move to keys that pack leaves free. Defaults only apply to new installs;
     * {@link #clashes()} catches existing bindings that collide.
     */
    private static final boolean SAO = net.neoforged.fml.ModList.get().isLoaded("saomod");

    public static final KeyMapping MENU = key("key.ultmap.menu", SAO ? GLFW.GLFW_KEY_SEMICOLON : GLFW.GLFW_KEY_Y);
    public static final KeyMapping ZOOM = key("key.ultmap.zoom", SAO ? GLFW.GLFW_KEY_EQUAL : GLFW.GLFW_KEY_Z);
    public static final KeyMapping ADD_WAYPOINT = key("key.ultmap.add_waypoint", SAO ? GLFW.GLFW_KEY_APOSTROPHE : GLFW.GLFW_KEY_B);
    public static final KeyMapping TOGGLE = key("key.ultmap.toggle", GLFW.GLFW_KEY_UNKNOWN);
    /** Unbound by default outside SAO so it can't clash with a modpack; set it in Controls. */
    public static final KeyMapping RALLY = key("key.ultmap.rally", SAO ? GLFW.GLFW_KEY_PERIOD : GLFW.GLFW_KEY_UNKNOWN);

    private static final KeyMapping[] OURS = {MENU, ZOOM, ADD_WAYPOINT, TOGGLE, RALLY};

    private Keys() {}

    /** The key as shown in Controls (e.g. "Y" or ";"), or "an unbound key" so messages still read well. */
    public static String label(KeyMapping key) {
        return key.isUnbound() ? "an unbound key" : key.getTranslatedKeyMessage().getString();
    }

    /** "Open UltMap Menu (Y) = Cat Transform" for every UltMap key that shares its key with another mod's or the game's. */
    public static java.util.List<String> clashes() {
        java.util.List<String> out = new java.util.ArrayList<>();
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        for (KeyMapping ours : OURS) {
            if (ours.isUnbound()) continue;
            for (KeyMapping other : mc.options.keyMappings) {
                if (java.util.Arrays.asList(OURS).contains(other) || !ours.same(other)) continue;
                out.add(net.minecraft.network.chat.Component.translatable(ours.getName()).getString()
                        + " (" + ours.getTranslatedKeyMessage().getString() + ") = "
                        + net.minecraft.network.chat.Component.translatable(other.getName()).getString());
            }
        }
        return out;
    }

    private static KeyMapping key(String name, int glfwKey) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, glfwKey, CATEGORY);
    }

    static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(MENU);
        event.register(ZOOM);
        event.register(ADD_WAYPOINT);
        event.register(TOGGLE);
        event.register(RALLY);
    }
}
