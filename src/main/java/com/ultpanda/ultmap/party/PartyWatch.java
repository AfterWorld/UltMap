package com.ultpanda.ultmap.party;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Party alerts: a toast when a party member's health drops low, when they go down, and when they come
 * online or go offline. Fair play: health only for players the game already has loaded around you
 * (their normal entity data), online/offline only from the tab list. Nothing extra is asked of the server.
 */
public final class PartyWatch {
    private static final int CHECK_EVERY_TICKS = 5;
    /** After joining, the tab list fills in over a few seconds: don't announce all of it as "came online". */
    private static final long JOIN_GRACE_MS = 10_000;
    private static final int OFFLINE_COLOR = 0xFFB0BEC5, ONLINE_COLOR = PartyRules.HEALTHY;

    /** Everyone in the tab list at the last check (lower case → name as shown). */
    private static final Map<String, String> online = new HashMap<>();
    private static final Set<String> low = new HashSet<>();
    private static final Set<String> down = new HashSet<>();
    private static ClientPacketListener connection;
    private static long quietUntil;
    private static int ticks;

    private PartyWatch() {}

    public static void tick(Minecraft mc) {
        if (++ticks % CHECK_EVERY_TICKS != 0) return;
        ClientPacketListener conn = mc.getConnection();
        if (conn != connection) { // new server: start over quietly (dimension changes keep the same connection)
            connection = conn;
            online.clear();
            low.clear();
            down.clear();
            quietUntil = System.currentTimeMillis() + JOIN_GRACE_MS;
        }
        if (conn == null || mc.level == null || mc.player == null) return;
        int percent = Settings.get().partyAlertPercent;
        boolean speak = percent > 0 && System.currentTimeMillis() >= quietUntil;

        // Online / offline, from the tab list.
        // Everyone is compared, not just members, so adding someone to the party doesn't count as "came online".
        Map<String, String> now = new HashMap<>();
        for (String name : Party.onlinePlayers()) now.put(name.toLowerCase(Locale.ROOT), name);
        if (speak) {
            for (Map.Entry<String, String> e : online.entrySet()) {
                if (!now.containsKey(e.getKey()) && Party.isMember(e.getValue())) {
                    alert(mc, e.getValue() + " went offline", OFFLINE_COLOR, false);
                }
            }
            for (Map.Entry<String, String> e : now.entrySet()) {
                if (!online.containsKey(e.getKey()) && Party.isMember(e.getValue())) {
                    alert(mc, e.getValue() + " is online", ONLINE_COLOR, false);
                }
            }
        }
        for (String gone : online.keySet()) {
            if (!now.containsKey(gone)) {
                low.remove(gone);
                down.remove(gone);
            }
        }
        online.clear();
        online.putAll(now);

        // Health, only for party members the game has loaded near you.
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player) continue;
            String name = p.getGameProfile().name();
            if (!Party.isMember(name)) continue;
            String key = name.toLowerCase(Locale.ROOT);
            double h = Party.health(p);
            if (h <= 0) {
                if (down.add(key) && speak) alert(mc, name + " is down!", PartyRules.LOW, true);
                continue;
            }
            down.remove(key);
            if (PartyRules.isLow(h, percent)) {
                if (low.add(key) && speak) {
                    alert(mc, name + ": low health (" + Math.round(h * 100) + "%)", PartyRules.LOW, true);
                }
            } else if (PartyRules.recovered(h, percent)) {
                low.remove(key);
            }
        }
    }

    private static void alert(Minecraft mc, String text, int color, boolean urgent) {
        MapState.showToast("Party", text, color);
        if (urgent && Settings.get().zoneSound) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 0.8f));
        }
    }
}
