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

    public static final KeyMapping MENU = key("key.ultmap.menu", GLFW.GLFW_KEY_Y);
    public static final KeyMapping ZOOM = key("key.ultmap.zoom", GLFW.GLFW_KEY_Z);
    public static final KeyMapping ADD_WAYPOINT = key("key.ultmap.add_waypoint", GLFW.GLFW_KEY_B);
    public static final KeyMapping TOGGLE = key("key.ultmap.toggle", GLFW.GLFW_KEY_UNKNOWN);
    /** Unbound by default so it can't clash with the modpack; set it in Controls. */
    public static final KeyMapping RALLY = key("key.ultmap.rally", GLFW.GLFW_KEY_UNKNOWN);

    private Keys() {}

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
