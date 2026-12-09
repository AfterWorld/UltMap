package com.ultpanda.ultmap;

import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.data.WorldKeys;
import com.ultpanda.ultmap.screen.UltScreen;
import com.ultpanda.ultmap.party.Party;
import com.ultpanda.ultmap.share.ChatShare;
import com.ultpanda.ultmap.zone.SafeZone;
import com.ultpanda.ultmap.zone.ZoneEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Per-tick work: keys, chunk scanning, map saving, minimap repaint and safe-zone enter/leave messages. */
final class ClientEvents {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static ClientLevel lastLevel;
    private static boolean deathHandled;
    /** Key clashes are reported once per game start, on the first world you join. */
    private static boolean keysChecked;

    private ClientEvents() {}

    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;

        if (level == null || player == null) {
            if (lastLevel != null) leaveWorld();
            return;
        }
        if (level != lastLevel) enterLevel(level);

        MapState.CACHE.tick();
        handleKeys(mc, player);

        int px = Mth.floor(player.getX()), pz = Mth.floor(player.getZ());
        int py = Mth.floor(player.getY());

        // Keep the area around the player scanned. Small budget per tick so there is never a lag spike.
        // (The minimap itself repaints in MinimapHud, at the screen's frame rate.)
        boolean changed = MapState.CACHE.refresh(level, px >> 4, pz >> 4, 6, 6, MapState.caveMode, py + 1);
        if (changed) MapState.minimapDirty = true;

        trackDeath(mc, player);
        trackZone(player);
        BossMarkers.tick(level, player);
        com.ultpanda.ultmap.npc.Npcs.tick(level, player);
        ChatShare.tick();
        NearbyAlert.tick(mc, level, player);
        com.ultpanda.ultmap.party.PartyWatch.tick(mc);
        com.ultpanda.ultmap.party.Rally.tick();
        com.ultpanda.ultmap.web.WebMapSync.tick();
    }

    private static void enterLevel(ClientLevel level) {
        lastLevel = level;
        String worldKey = WorldKeys.current();
        MapState.dimension = level.dimension().identifier().toString();
        MapState.caveMode = MapState.dimension.equals("minecraft:the_nether");
        MapState.ZONES.load(worldKey);
        MapState.WAYPOINTS.load(worldKey);
        Party.MANUAL.load(worldKey);
        com.ultpanda.ultmap.pk.Pk.TAGS.load(worldKey);
        MapState.CACHE.open(FMLPaths.GAMEDIR.get().resolve(UltMap.MODID).resolve("maps")
                .resolve(worldKey).resolve(WorldKeys.safe(MapState.dimension)));
        MapState.currentZone = null;
        MapState.minimapDirty = true;
        NearbyAlert.reset();
        ZoneEvents.reset();
        BossMarkers.reset();
        com.ultpanda.ultmap.npc.Npcs.reset();
        if (!keysChecked) {
            keysChecked = true;
            reportKeyClashes();
        }
    }

    /** Two mods on one key both fire (for example opening the map while using an SAO skill): say so in chat. */
    private static void reportKeyClashes() {
        List<String> clashes = Keys.clashes();
        if (clashes.isEmpty()) return;
        var chat = Minecraft.getInstance().gui.hud.getChat();
        chat.addClientSystemMessage(net.minecraft.network.chat.Component.literal(
                "[UltMap] These keys are also used by something else, so both fire. Change them in Options > Controls > Key Binds > UltMap:"));
        for (String c : clashes) chat.addClientSystemMessage(net.minecraft.network.chat.Component.literal("  " + c));
    }

    private static void leaveWorld() {
        lastLevel = null;
        com.ultpanda.ultmap.npc.Npcs.reset();
        MapState.CACHE.close();
        MapState.ZONES.unload();
        MapState.WAYPOINTS.unload();
        Party.MANUAL.unload();
        com.ultpanda.ultmap.pk.Pk.TAGS.unload();
        MapState.currentZone = null;
        NearbyAlert.reset();
        ZoneEvents.reset();
        BossMarkers.reset();
        ChatShare.clearQueue();
        com.ultpanda.ultmap.party.Rally.reset();
    }

    private static void handleKeys(Minecraft mc, LocalPlayer player) {
        Settings s = Settings.get();
        while (Keys.MENU.consumeClick()) {
            if (mc.gui.screen() == null) UltScreen.open();
        }
        while (Keys.ZOOM.consumeClick()) {
            s.cycleZoom();
            Settings.save();
            MapState.showBanner("Minimap: " + s.zoomBlocks() + " blocks across", 0xFFE6E9EF);
        }
        while (Keys.TOGGLE.consumeClick()) {
            s.enabled = !s.enabled;
            Settings.save();
        }
        while (Keys.RALLY.consumeClick()) {
            com.ultpanda.ultmap.party.Rally.atCrosshair();
        }
        while (Keys.ADD_WAYPOINT.consumeClick()) {
            Waypoint w = new Waypoint();
            int count = MapState.WAYPOINTS.all().size();
            w.name = "Waypoint " + (count + 1);
            w.dimension = MapState.dimension;
            w.x = Mth.floor(player.getX());
            w.y = Mth.floor(player.getY());
            w.z = Mth.floor(player.getZ());
            w.color = Palette.byIndex(count + 1);
            MapState.WAYPOINTS.add(w);
            MapState.markersChanged();
            MapState.showBanner("Added " + w.name + "  (rename it in the Y menu)", 0xFF000000 | w.color);
        }
    }

    /** When the death screen opens, mark the spot. Keeps only the most recent few. */
    private static void trackDeath(Minecraft mc, LocalPlayer player) {
        if (mc.gui.screen() instanceof DeathScreen) {
            if (deathHandled) return;
            deathHandled = true;
            Settings s = Settings.get();
            if (!s.deathWaypoints) return;

            Waypoint w = new Waypoint();
            w.name = "Death " + LocalTime.now().format(CLOCK);
            w.dimension = MapState.dimension;
            w.x = Mth.floor(player.getX());
            w.y = Mth.floor(player.getY());
            w.z = Mth.floor(player.getZ());
            w.color = 0xFF5252;
            w.death = true;

            List<Waypoint> deaths = new ArrayList<>();
            for (Waypoint e : MapState.WAYPOINTS.all()) if (e.death) deaths.add(e);
            for (int i = 0; i <= deaths.size() - s.deathWaypointsKept; i++) MapState.WAYPOINTS.remove(deaths.get(i));
            MapState.WAYPOINTS.add(w);
            MapState.markersChanged();
            MapState.showBanner("Death point saved at " + w.x + ", " + w.y + ", " + w.z, 0xFFFF8A80);
        } else if (mc.gui.screen() == null) {
            deathHandled = false;
        }
    }

    private static void trackZone(LocalPlayer player) {
        // Zone outlines use block positions; shift by half a block so the player's block center lines up.
        SafeZone zone = MapState.ZONES.zoneAt(MapState.dimension, player.getX() - 0.5, player.getZ() - 0.5);
        SafeZone previous = MapState.currentZone;
        if (zone == previous) return;
        MapState.currentZone = zone;
        ZoneEvents.drawnZoneChanged(zone, previous);
    }
}
