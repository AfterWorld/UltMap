package com.ultpanda.ultmap.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Groups markers that would overlap on screen, so a crowd at spawn shows as one head with a
 * "+6" bubble instead of a pile of unreadable names. Pure logic, no game classes.
 */
public final class Clusters {
    private Clusters() {}

    /** One group of markers drawn as a single icon. The first member is the one shown (the nearest). */
    public record Group<T>(List<T> members, double x, double y) {
        public T first() {
            return members.get(0);
        }

        public int extra() {
            return members.size() - 1;
        }
    }

    /**
     * @param items  markers in priority order (nearest first); the first of each group is the one drawn
     * @param radius markers closer than this (in screen pixels) to a group's icon join that group
     */
    public static <T> List<Group<T>> group(List<T> items, ToDoubleFunction<T> x, ToDoubleFunction<T> y, double radius) {
        List<Group<T>> groups = new ArrayList<>();
        double r2 = radius * radius;
        for (T item : items) {
            double ix = x.applyAsDouble(item), iy = y.applyAsDouble(item);
            Group<T> home = null;
            for (Group<T> g : groups) {
                double dx = g.x() - ix, dy = g.y() - iy;
                if (dx * dx + dy * dy < r2) {
                    home = g;
                    break;
                }
            }
            if (home != null) {
                home.members().add(item);
            } else {
                List<T> members = new ArrayList<>();
                members.add(item);
                groups.add(new Group<>(members, ix, iy));
            }
        }
        return groups;
    }
}
