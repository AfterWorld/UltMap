package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.share.ShareCodes;
import com.ultpanda.ultmap.zone.SafeZone;

/** Adds shared waypoints and zones, skipping ones the player already has. */
final class Importer {
    private Importer() {}

    /** Returns {added, skipped}. */
    static int[] add(ShareCodes.Bundle bundle) {
        int added = 0, skipped = 0;
        for (Waypoint w : bundle.waypoints()) {
            if (hasWaypoint(w)) {
                skipped++;
            } else {
                MapState.WAYPOINTS.add(w);
                added++;
            }
        }
        for (SafeZone z : bundle.zones()) {
            if (hasZone(z)) {
                skipped++;
            } else {
                MapState.ZONES.add(z);
                added++;
            }
        }
        if (added > 0) MapState.markersChanged();
        return new int[]{added, skipped};
    }

    private static boolean hasWaypoint(Waypoint w) {
        for (Waypoint e : MapState.WAYPOINTS.all()) {
            if (e.dimension.equals(w.dimension) && e.x == w.x && e.y == w.y && e.z == w.z && e.name.equals(w.name)) return true;
        }
        return false;
    }

    private static boolean hasZone(SafeZone z) {
        for (SafeZone e : MapState.ZONES.all()) {
            if (!e.dimension.equals(z.dimension) || e.points.size() != z.points.size()) continue;
            boolean same = true;
            for (int i = 0; i < e.points.size() && same; i++) {
                same = e.points.get(i).x == z.points.get(i).x && e.points.get(i).z == z.points.get(i).z;
            }
            if (same) return true;
        }
        return false;
    }
}
