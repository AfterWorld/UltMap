package com.ultpanda.ultmap.party;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.share.ChatShare;
import com.ultpanda.ultmap.share.ShareCodes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Party rally points: "meet here". You ping a spot (the block you look at, or a point on the big map) and it goes
 * to your party through the same whispers as "Send to my party", so no server plugin is needed. Party members
 * with UltMap get a flag marker on both maps, the compass bar and in the world, plus a chime. Rallies expire
 * after {@link #LIFETIME_MS} and are never saved, so they can't clutter the waypoint list.
 *
 * Only party members can drop a rally on you, at most one each, and a sender can't spam: one rally per
 * {@link #MIN_GAP_MS}. A rally from anyone else is ignored.
 */
public final class Rally {
    public static final long LIFETIME_MS = 5 * 60_000;
    static final long MIN_GAP_MS = 3_000;
    static final long SEND_GAP_MS = 5_000;
    private static long lastSent;
    /** How far "where I'm looking" reaches. Only loaded blocks can be hit, so this never reveals anything. */
    static final double REACH = 256;
    public static final int COLOR = 0xFFB300;
    private static final String SELF = "\u0000self";

    private record Active(Waypoint waypoint, long until) {}

    /** Active rallies by sender (lower case); your own is under {@link #SELF}. */
    private static final Map<String, Active> ACTIVE = new HashMap<>();
    private static final Map<String, Long> LAST_FROM = new HashMap<>();

    private Rally() {}

    /** Rally where the crosshair points (any loaded block up to {@link #REACH} away), or where you stand. */
    public static void atCrosshair() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;
        HitResult hit = p.pick(REACH, 1.0f, false);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            var pos = block.getBlockPos();
            send(pos.getX(), pos.getY() + 1, pos.getZ());
        } else {
            send(Mth.floor(p.getX()), Mth.floor(p.getY()), Mth.floor(p.getZ()));
        }
    }

    /** Sends a rally at this block to the party and shows it on your own map. */
    public static void send(int x, int y, int z) {
        long now = System.currentTimeMillis();
        if (now - lastSent < SEND_GAP_MS) { // each rally is a whisper per member: keep the server's spam filter happy
            MapState.showBanner("Wait a few seconds before the next rally.", 0xFFFF8A80);
            return;
        }
        Waypoint w = rallyAt(x, y, z, MapState.dimension, "Rally (you)");
        String message = "[UltMap] Rally at " + x + ", " + y + ", " + z + " (" + ChatShare.shortDim(w.dimension) + ") "
                + ShareCodes.encode(List.of(w), List.of());
        int sent = ChatShare.sendToParty(message);
        if (sent == 0) {
            MapState.showBanner("Nobody in your party is online. Add members in Y > Party & SAO.", 0xFFFF8A80);
            return;
        }
        lastSent = now;
        place(SELF, w);
        MapState.showToast("Rally", "Sent to " + sent + (sent == 1 ? " party member" : " party members"), 0xFF000000 | COLOR);
    }

    /** True if this shared code is a rally (one waypoint with the rally flag, nothing else). */
    public static boolean isRally(ShareCodes.Bundle bundle) {
        return bundle.zones().isEmpty() && bundle.waypoints().size() == 1 && bundle.waypoints().get(0).isRally();
    }

    /** A rally arrived in chat. Only party members' rallies are shown; the name is ours, never the sender's text. */
    public static void receive(String from, ShareCodes.Bundle bundle) {
        Minecraft mc = Minecraft.getInstance();
        if (from == null || mc.player == null || !Party.isMember(from)) return;
        String key = from.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        Long last = LAST_FROM.get(key);
        if (last != null && now - last < MIN_GAP_MS) return;
        LAST_FROM.put(key, now);

        Waypoint in = bundle.waypoints().get(0);
        Waypoint w = rallyAt(in.x, in.y, in.z, in.dimension, "Rally: " + from);
        place(key, w);
        String where = w.dimension.equals(MapState.dimension)
                ? com.ultpanda.ultmap.hud.Draw.distance(Math.hypot(w.x + 0.5 - mc.player.getX(), w.z + 0.5 - mc.player.getZ())) + " away"
                : "in " + ChatShare.shortDim(w.dimension);
        MapState.showToast("Rally: " + from, where, 0xFF000000 | COLOR);
        if (Settings.get().zoneSound) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.0f));
        }
    }

    /** Called every client tick: removes rallies that ran out. */
    public static void tick() {
        if (ACTIVE.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Iterator<Active> it = ACTIVE.values().iterator(); it.hasNext(); ) {
            Active a = it.next();
            if (now < a.until() && MapState.WAYPOINTS.all().contains(a.waypoint())) continue;
            MapState.WAYPOINTS.removeTemporary(a.waypoint());
            it.remove();
            changed = true;
        }
        if (changed) MapState.markersChanged();
    }

    /** Leaving the world: the waypoint store unloads, so just forget our bookkeeping. */
    public static void reset() {
        ACTIVE.clear();
        LAST_FROM.clear();
    }

    private static void place(String key, Waypoint w) {
        Active old = ACTIVE.remove(key);
        if (old != null) MapState.WAYPOINTS.removeTemporary(old.waypoint());
        MapState.WAYPOINTS.addTemporary(w); // not saved, and never loaded back if another save writes it
        ACTIVE.put(key, new Active(w, System.currentTimeMillis() + LIFETIME_MS));
        MapState.markersChanged();
    }

    private static Waypoint rallyAt(int x, int y, int z, String dimension, String name) {
        Waypoint w = new Waypoint();
        w.name = name;
        w.dimension = dimension;
        w.x = x;
        w.y = y;
        w.z = z;
        w.color = COLOR;
        w.icon = Waypoint.ICON_RALLY;
        return w;
    }
}
