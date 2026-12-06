package com.ultpanda.ultmap.zone;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/**
 * "Entering / Leaving Safe Zone" toasts, from two sources: safe zones you drew, and the server's own
 * announcements. When both fire for the same step, only one toast shows.
 */
public final class ZoneEvents {
    private static final int LEAVE_COLOR = 0xFFFFB74D;
    private static final long DEDUPE_MS = 4000;
    private static final boolean SAO_MOD = net.neoforged.fml.ModList.get().isLoaded("saomod");
    private static Boolean lastEntering;
    private static long lastAt;

    private ZoneEvents() {}

    /** A drawn zone was entered (zone != null) or left (previous != null). */
    public static void drawnZoneChanged(SafeZone zone, SafeZone previous) {
        if (zone != null) announce(true, zone.name, 0xFF000000 | zone.color);
        else if (!MapState.serverSafeZone) announce(false, previous.name, LEAVE_COLOR);
    }

    /** Server system messages (chat and action bar). Player chat is never read for this. */
    public static void onChat(ClientChatReceivedEvent event) {
        if (!(event instanceof ClientChatReceivedEvent.System)) return;
        Settings s = Settings.get();
        if (!s.serverZoneMessages) return;
        ZoneAnnouncement.Kind kind = ZoneAnnouncement.parse(event.getMessage().getString(),
                s.serverZoneEnterPhrase, s.serverZoneLeavePhrase);
        if (kind == null) return;
        boolean entering = kind == ZoneAnnouncement.Kind.ENTER;
        if (MapState.serverSafeZone == entering) return;
        MapState.serverSafeZone = entering;
        MapState.minimapDirty = true;
        SafeZone drawn = MapState.currentZone;
        if (entering) announce(true, drawn != null ? drawn.name : null, drawn != null ? 0xFF000000 | drawn.color : 0xFF8FE08F);
        else if (drawn == null) announce(false, null, LEAVE_COLOR);
    }

    public static void reset() {
        MapState.serverSafeZone = false;
        lastEntering = null;
    }

    private static void announce(boolean entering, String name, int color) {
        long now = System.currentTimeMillis();
        if (lastEntering != null && lastEntering == entering && now - lastAt < DEDUPE_MS) return;
        lastEntering = entering;
        lastAt = now;

        Minecraft mc = Minecraft.getInstance();
        Settings s = Settings.get();
        // The SAO mod already shows its own "<Town> / Safe Zone" banner on the way in, but nothing on the way out.
        if (entering && SAO_MOD) return;
        String title = entering ? (name == null ? "Safe Zone" : name) : "Leaving Safe Zone";
        String subtitle = entering ? "Entering Safe Zone" : name == null ? "" : name;
        if (s.sao()) {
            MapState.showToast(title, subtitle, color);
        } else {
            MapState.showBanner(entering ? "Entered safe zone" + (name == null ? "" : ": " + name)
                    : "Left safe zone" + (name == null ? "" : ": " + name), color);
        }
        if (s.zoneSound) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, entering ? 1.4f : 0.9f));
        }
        if (s.zoneChatMessage) {
            mc.gui.hud.getChat().addClientSystemMessage(Component.literal("[UltMap] " + title + (subtitle.isEmpty() ? "" : " - " + subtitle)));
        }
    }
}
