package com.ultpanda.ultmap.hud;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Name labels for (grouped) player heads. Every group gets its players' names; labels are placed
 * nearest-first, above the head or else below it, and never on top of another label.
 */
public final class NameLabels {
    private static final int MAX_LISTED = 3;

    private NameLabels() {}

    /** The lines to show for a group: up to 3 names, or 2 names and "and N more". */
    public static <T> List<String> lines(List<T> members, Function<T, String> name) {
        List<String> out = new ArrayList<>();
        if (members.size() <= MAX_LISTED) {
            for (T m : members) out.add(name.apply(m));
        } else {
            out.add(name.apply(members.get(0)));
            out.add(name.apply(members.get(1)));
            out.add("and " + (members.size() - 2) + " more");
        }
        return out;
    }

    /**
     * @param groups  nearest first (that order decides who gets the free space)
     * @param bounds  {minX, minY, maxX, maxY} labels must stay inside (e.g. the minimap)
     */
    public static <T> void draw(GuiGraphicsExtractor g, Font font, List<Clusters.Group<T>> groups,
                                Function<T, String> name, int headSize, int[] bounds) {
        draw(g, font, groups, name, headSize, bounds, m -> 0xFFFFFFFF);
    }

    /** Same, with each player's name in its own color (party members are green). */
    public static <T> void draw(GuiGraphicsExtractor g, Font font, List<Clusters.Group<T>> groups,
                                Function<T, String> name, int headSize, int[] bounds, Function<T, Integer> colorOf) {
        draw(g, font, groups, name, headSize, bounds, colorOf, null);
    }

    /** Same, and no label may cover {@code keepClear} ({x1, y1, x2, y2}, e.g. your own arrow), or null. */
    public static <T> void draw(GuiGraphicsExtractor g, Font font, List<Clusters.Group<T>> groups,
                                Function<T, String> name, int headSize, int[] bounds, Function<T, Integer> colorOf,
                                int[] keepClear) {
        List<int[]> placed = new ArrayList<>();
        if (keepClear != null) placed.add(keepClear);
        int lineH = Draw.LINE_H + 1;
        for (Clusters.Group<T> group : groups) {
            List<String> lines = lines(group.members(), name);
            int w = 0;
            for (String l : lines) w = Math.max(w, font.width(l));
            int h = lines.size() * lineH;
            int cx = (int) group.x(), cy = (int) group.y();
            int x1 = cx - w / 2 - 2, x2 = cx + w / 2 + 3;
            if (x1 < bounds[0]) { x2 += bounds[0] - x1; x1 = bounds[0]; }
            if (x2 > bounds[2]) { x1 -= x2 - bounds[2]; x2 = bounds[2]; }

            int[] above = {x1, cy - headSize / 2 - 2 - h, x2, cy - headSize / 2 - 1};
            int[] below = {x1, cy + headSize / 2 + 2, x2, cy + headSize / 2 + 3 + h};
            int[] spot = fits(above, placed, bounds) ? above : fits(below, placed, bounds) ? below : null;
            if (spot == null) continue; // no room: the head alone still shows

            placed.add(spot);
            g.fill(spot[0], spot[1], spot[2], spot[3], 0xB0000000);
            int ty = spot[1] + 1;
            boolean hasMore = group.members().size() > MAX_LISTED; // last line is "and N more"
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i);
                int color = hasMore && i == lines.size() - 1 ? 0xFFB8BEC8 : colorOf.apply(group.members().get(i));
                g.text(font, l, (spot[0] + spot[2]) / 2 - font.width(l) / 2, ty, color, false);
                ty += lineH;
            }
        }
    }

    static boolean fits(int[] r, List<int[]> placed, int[] bounds) {
        if (r[1] < bounds[1] || r[3] > bounds[3]) return false;
        for (int[] p : placed) {
            if (r[0] < p[2] && p[0] < r[2] && r[1] < p[3] && p[1] < r[3]) return false;
        }
        return true;
    }
}
