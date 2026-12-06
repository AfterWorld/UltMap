package com.ultpanda.ultmap.zone;

import com.google.gson.reflect.TypeToken;
import com.ultpanda.ultmap.data.JsonListStore;

import java.util.ArrayList;
import java.util.List;

/** Safe zones for the current world, saved to config/ultmap/zones/&lt;world&gt;.json. */
public final class ZoneStore extends JsonListStore<SafeZone> {
    public ZoneStore() {
        super("zones", new TypeToken<List<SafeZone>>() {}.getType(), SafeZone::isValid);
    }

    public List<SafeZone> inDimension(String dimension) {
        List<SafeZone> out = new ArrayList<>();
        for (SafeZone z : items) if (dimension.equals(z.dimension)) out.add(z);
        return out;
    }

    public SafeZone zoneAt(String dimension, double x, double z) {
        // Later zones are drawn on top, so check them first.
        for (int i = items.size() - 1; i >= 0; i--) {
            SafeZone zone = items.get(i);
            if (dimension.equals(zone.dimension) && zone.contains(x, z, 0.75)) return zone;
        }
        return null;
    }
}
