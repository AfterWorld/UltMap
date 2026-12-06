package com.ultpanda.ultmap;

import com.ultpanda.ultmap.hud.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Popup when another player comes within {@link Settings#nearbyAlertBlocks} of you.
 * Only players the game has already loaded around you are checked, like everything else in UltMap.
 *
 * Someone has to step a little further out ({@link #REARM_EXTRA} blocks) before they can alert again,
 * and each player alerts at most once per {@link #COOLDOWN_MS}, so walking along the edge never spams.
 */
final class NearbyAlert {
    static final double REARM_EXTRA = 10;
    static final long COOLDOWN_MS = 60_000;
    private static final int NAMES_LISTED = 2;
    private static final int COLOR = 0xFF80D8FF;

    /** Players inside the radius right now (already alerted, or still cooling down). */
    private static final Set<UUID> inside = new HashSet<>();
    private static final Map<UUID, Long> lastAlert = new HashMap<>();

    private NearbyAlert() {}

    /** New world or dimension: start fresh, but keep cooldowns so a quick relog doesn't re-alert. */
    static void reset() {
        inside.clear();
    }

    static void tick(Minecraft mc, ClientLevel level, LocalPlayer self) {
        int radius = Settings.get().nearbyAlertBlocks;
        if (radius <= 0) {
            inside.clear();
            return;
        }
        long now = System.currentTimeMillis();
        List<String> arrived = new ArrayList<>();
        double nearest = Double.MAX_VALUE;
        Set<UUID> loaded = new HashSet<>();

        for (AbstractClientPlayer other : level.players()) {
            if (other == self || other.isSpectator() || other.isInvisibleTo(self)) continue;
            UUID id = other.getUUID();
            loaded.add(id);
            double dist = Math.hypot(other.getX() - self.getX(), other.getZ() - self.getZ());
            if (inside.contains(id)) {
                if (dist > radius + REARM_EXTRA) inside.remove(id);
                continue;
            }
            if (dist > radius) continue;
            inside.add(id);
            Long last = lastAlert.get(id);
            if (last != null && now - last < COOLDOWN_MS) continue;
            lastAlert.put(id, now);
            arrived.add(other.getGameProfile().name());
            nearest = Math.min(nearest, dist);
        }
        // Someone who unloaded (logged off, teleported) can alert again when they come back.
        inside.retainAll(loaded);
        if (arrived.isEmpty()) return;

        lastAlert.values().removeIf(t -> now - t > COOLDOWN_MS); // never grows without bound
        Settings s = Settings.get();
        MapState.showBanner(message(arrived, nearest), COLOR);
        if (s.zoneSound) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.2f));
        }
    }

    /** "Steve is nearby (42m)" or "Nearby: Steve, Alex and 2 more". */
    static String message(List<String> names, double nearestBlocks) {
        if (names.size() == 1) return names.get(0) + " is nearby (" + Draw.distance(nearestBlocks) + ")";
        StringBuilder sb = new StringBuilder("Nearby: ");
        int listed = names.size() <= NAMES_LISTED + 1 ? names.size() : NAMES_LISTED;
        for (int i = 0; i < listed; i++) {
            if (i > 0) sb.append(i == names.size() - 1 ? " and " : ", ");
            sb.append(names.get(i));
        }
        if (listed < names.size()) sb.append(" and ").append(names.size() - listed).append(" more");
        return sb.toString();
    }
}
