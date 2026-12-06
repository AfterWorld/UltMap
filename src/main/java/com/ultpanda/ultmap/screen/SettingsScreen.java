package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.Consumer;
import java.util.function.Function;

/** Every option as a clear ON/OFF button. Changes save immediately. */
public final class SettingsScreen extends UltScreen {
    private static final int COL_W = 180;
    private static final int ROW = 22;

    public SettingsScreen() {
        super("Settings");
    }

    /** Opened from the Mods menu ("Config" button). */
    public SettingsScreen(net.minecraft.client.gui.screens.Screen parent) {
        super("UltMap Settings", parent);
    }

    @Override
    protected Tab tab() {
        return Tab.SETTINGS;
    }

    @Override
    protected void addContent() {
        Settings s = Settings.get();
        int left = width / 2 - COL_W - 6, right = width / 2 + 6;

        // Left column: the minimap itself.
        int y = TOP + 20;
        y = toggle(left, y, "Minimap", st -> st.enabled, (st) -> st.enabled = !st.enabled);
        // Two half-width buttons share a row so everything still fits at GUI scale 4 (1080p "Auto").
        int half = (COL_W - 4) / 2;
        net.minecraft.client.gui.components.Button move = button(left, y, half, "Move minimap...",
                () -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new LayoutScreen(this)));
        move.active = net.minecraft.client.Minecraft.getInstance().level != null; // needs the game behind it
        button(left + COL_W - half, y, half, "Web map...",
                () -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new WebMapScreen(this)));
        y += ROW;
        button(left, y, COL_W, "Style: " + s.styleLabel(), () -> change(Settings::cycleStyle));
        y += ROW;
        button(left, y, COL_W, "Quality: " + s.quality.label, () -> change(st -> st.quality = st.quality.next()));
        y += ROW;
        button(left, y, COL_W, "Zoom: " + s.zoomBlocks() + " blocks across (" + com.ultpanda.ultmap.Keys.label(com.ultpanda.ultmap.Keys.ZOOM) + ")",
                () -> change(Settings::cycleZoom));
        y += ROW;
        y = toggle(left, y, "Coordinates", st -> st.showCoords, st -> st.showCoords = !st.showCoords);
        y = toggle(left, y, "Biome name", st -> st.showBiome, st -> st.showBiome = !st.showBiome);
        y = toggle(left, y, "Zone name under map", st -> st.showZoneStatus, st -> st.showZoneStatus = !st.showZoneStatus);
        button(left, y, COL_W, "Nearby alert: " + (s.nearbyAlertBlocks > 0 ? s.nearbyAlertBlocks + " blocks" : "OFF"),
                () -> change(Settings::cycleNearbyAlert));

        // Right column: what is drawn on top.
        y = TOP + 20;
        button(right, y, COL_W, "Players: " + (s.showPlayers ? s.playerIcons.label : "OFF"), () -> change(Settings::cyclePlayers));
        y += ROW;
        // OFF -> names -> names with distance -> OFF
        String names = !s.showPlayerNames ? "OFF" : s.showPlayerDistance ? "Names + distance" : "Names";
        button(right, y, COL_W, "Player labels: " + names, () -> change(st -> {
            if (!st.showPlayerNames) {
                st.showPlayerNames = true;
                st.showPlayerDistance = false;
            } else if (!st.showPlayerDistance) {
                st.showPlayerDistance = true;
            } else {
                st.showPlayerNames = false;
            }
        }));
        y += ROW;
        y = toggle(right, y, "Waypoints on minimap", st -> st.showWaypoints, st -> st.showWaypoints = !st.showWaypoints);
        y = toggle(right, y, "Waypoint labels in world", st -> st.waypointLabelsInWorld, st -> st.waypointLabelsInWorld = !st.waypointLabelsInWorld);
        y = toggle(right, y, "Arrows to safe zones", st -> st.zoneArrows, st -> st.zoneArrows = !st.zoneArrows);
        y = toggle(right, y, "Zone borders in world", st -> st.zoneBordersInWorld, st -> st.zoneBordersInWorld = !st.zoneBordersInWorld);
        y = toggle(right, y, "Alert sounds", st -> st.zoneSound, st -> st.zoneSound = !st.zoneSound);
        y = toggle(right, y, "Chat message on enter/leave", st -> st.zoneChatMessage, st -> st.zoneChatMessage = !st.zoneChatMessage);
        toggle(right, y, "Death waypoints (keep " + s.deathWaypointsKept + ")", st -> st.deathWaypoints, st -> st.deathWaypoints = !st.deathWaypoints);
    }

    private int toggle(int x, int y, String label, Function<Settings, Boolean> read, Consumer<Settings> flip) {
        boolean on = read.apply(Settings.get());
        button(x, y, COL_W, label + ": " + (on ? "ON" : "OFF"), () -> change(flip));
        return y + ROW;
    }

    private void change(Consumer<Settings> edit) {
        edit.accept(Settings.get());
        Settings.save();
        MapState.minimapDirty = true;
        refresh();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int left = width / 2 - COL_W - 6, right = width / 2 + 6;
        if (standalone()) g.text(font, "UltMap Settings", 8, TAB_Y + 6, 0xFFFFFFFF, true);
        g.text(font, "Minimap", left, TOP + 8, 0xFFFFD866, true);
        g.text(font, "Markers & Zones", right, TOP + 8, 0xFFFFD866, true);
        String keys = "Keys: Y menu  |  Z zoom  |  B add waypoint.  Party, compass bar and boss markers: Party & SAO tab.";
        g.text(font, keys, width / 2 - font.width(keys) / 2, height - 16, 0xFF9AA3B0, false);
    }
}
