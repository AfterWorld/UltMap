package com.ultpanda.ultmap;

import com.mojang.logging.LogUtils;
import com.ultpanda.ultmap.hud.MinimapHud;
import com.ultpanda.ultmap.hud.WorldOverlay;
import com.ultpanda.ultmap.share.ChatShare;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import com.ultpanda.ultmap.screen.SettingsScreen;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * UltMap entry point. Client-only: the mod is skipped on dedicated servers.
 */
@Mod(value = UltMap.MODID, dist = Dist.CLIENT)
public final class UltMap {
    public static final String MODID = "ultmap";
    public static final Logger LOGGER = LogUtils.getLogger();

    public UltMap(IEventBus modBus, ModContainer container) {
        Settings.load();
        // "Config" button for UltMap in the Mods menu.
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new SettingsScreen(parent));
        modBus.addListener(Keys::register);
        modBus.addListener(UltMap::registerGuiLayers);
        NeoForge.EVENT_BUS.addListener(ClientEvents::onClientTick);
        NeoForge.EVENT_BUS.addListener(WorldOverlay::onComputeFov);
        NeoForge.EVENT_BUS.addListener(ChatShare::onChat);
        NeoForge.EVENT_BUS.addListener(com.ultpanda.ultmap.zone.ZoneEvents::onChat);
        NeoForge.EVENT_BUS.addListener(com.ultpanda.ultmap.hud.CompassBar::onBossBar);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        // World labels go under the minimap so the minimap is never covered.
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, id("world_overlay"), WorldOverlay::render);
        event.registerAbove(id("world_overlay"), id("minimap"), MinimapHud::render);
        event.registerAbove(id("minimap"), id("compass"), com.ultpanda.ultmap.hud.CompassBar::render);
        event.registerAbove(id("compass"), id("party_panel"), com.ultpanda.ultmap.hud.PartyPanel::render);
    }
}
