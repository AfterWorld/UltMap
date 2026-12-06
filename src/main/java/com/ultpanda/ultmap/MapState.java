package com.ultpanda.ultmap;

import com.ultpanda.ultmap.data.WaypointStore;
import com.ultpanda.ultmap.map.ChunkColorCache;
import com.ultpanda.ultmap.map.MapTexture;
import com.ultpanda.ultmap.share.PendingShare;
import com.ultpanda.ultmap.zone.SafeZone;
import com.ultpanda.ultmap.zone.ZoneStore;

import java.util.ArrayList;
import java.util.List;

/** Everything the minimap, the big map, the menus and the world overlay share. Client thread only. */
public final class MapState {
    public static final ChunkColorCache CACHE = new ChunkColorCache();
    public static final ZoneStore ZONES = new ZoneStore();
    public static final WaypointStore WAYPOINTS = new WaypointStore();
    public static final MapTexture MINIMAP_TEXTURE = new MapTexture(UltMap.id("minimap"));

    /** Dimension id of the current level, e.g. "minecraft:overworld". */
    public static String dimension = "";
    public static boolean caveMode;

    /** New terrain was scanned or markers changed: the minimap should repaint soon. */
    public static boolean minimapDirty = true;
    /** Goes up whenever zones or waypoints change, so open menus and maps know to refresh. */
    public static int version;

    /** Safe zone the player is standing in right now (null if none). */
    public static SafeZone currentZone;
    /** The server announced that we entered a safe zone (and hasn't announced leaving yet). */
    public static boolean serverSafeZone;
    public static String bannerText;
    public static int bannerColor;
    public static long bannerUntil;

    /** Waypoints and zones other players shared in chat, waiting for "Add" or "Ignore". */
    public static final List<PendingShare> PENDING_SHARES = new ArrayList<>();

    private MapState() {}

    public static void showBanner(String text, int color) {
        bannerText = text;
        bannerColor = color;
        bannerUntil = System.currentTimeMillis() + 3500;
    }

    /** SAO-style toast in the middle-top of the screen (SAO style); a plain banner in the Classic style. */
    public static String toastTitle, toastSubtitle;
    public static int toastColor;
    public static long toastStart, toastUntil;

    public static void showToast(String title, String subtitle, int color) {
        if (!Settings.get().sao()) {
            showBanner(subtitle == null || subtitle.isEmpty() ? title : title + ": " + subtitle, color);
            return;
        }
        toastTitle = title;
        toastSubtitle = subtitle;
        toastColor = color;
        toastStart = System.currentTimeMillis();
        toastUntil = toastStart + 3200;
    }

    /** True while standing in a drawn safe zone or one the server announced. */
    public static boolean inSafeZone() {
        return currentZone != null || serverSafeZone;
    }

    /** Call after adding, removing or changing a zone or waypoint. */
    public static void markersChanged() {
        minimapDirty = true;
        version++;
    }
}
