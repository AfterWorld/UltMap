package com.ultpanda.ultmap.data;

import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;

/** Waypoints for the current world, saved to config/ultmap/waypoints/&lt;world&gt;.json. */
public final class WaypointStore extends JsonListStore<Waypoint> {
    public WaypointStore() {
        super("waypoints", new TypeToken<List<Waypoint>>() {}.getType(), w -> w.isValid() && !w.isRally()); // rallies are temporary
    }

    public List<Waypoint> inDimension(String dimension) {
        List<Waypoint> out = new ArrayList<>();
        for (Waypoint w : items) if (dimension.equals(w.dimension)) out.add(w);
        return out;
    }

    public List<Waypoint> visibleIn(String dimension) {
        List<Waypoint> out = new ArrayList<>();
        for (Waypoint w : items) if (!w.hidden && dimension.equals(w.dimension)) out.add(w);
        return out;
    }
}
