package com.ultpanda.ultmap.data;

/** A named point the player marked. Shown on both maps and as a label in the world. */
public final class Waypoint {
    public String name = "Waypoint";
    public String dimension = "minecraft:overworld";
    public int x, y, z;
    public int color = Palette.RGB[1];
    public boolean hidden;
    /** Added automatically when you died. */
    public boolean death;
    /** Shown on the friends' web map. */
    public boolean web;
    /** Special map icon instead of initials: null, {@link #ICON_BOSS} or {@link #ICON_LABYRINTH}. */
    public String icon;

    public static final String ICON_BOSS = "boss";
    public static final String ICON_LABYRINTH = "labyrinth";
    /**
     * A party rally point (flag icon). Rallies are temporary: they expire after a few minutes and are never
     * loaded back from disk, so they can't pile up. Not offered in the editor's icon list.
     */
    public static final String ICON_RALLY = "rally";
    /** Order the editor's "Icon" button cycles through (null = the name's initials). */
    public static final String[] ICONS = {null, ICON_BOSS, ICON_LABYRINTH};

    /** Only known icon names survive (codes from other players are untrusted). */
    public static String validIcon(String icon) {
        return ICON_BOSS.equals(icon) || ICON_LABYRINTH.equals(icon) || ICON_RALLY.equals(icon) ? icon : null;
    }

    public static String iconLabel(String icon) {
        if (ICON_BOSS.equals(icon)) return "Boss room";
        if (ICON_LABYRINTH.equals(icon)) return "Labyrinth";
        if (ICON_RALLY.equals(icon)) return "Rally";
        return "Letters";
    }

    public static String nextIcon(String icon) {
        for (int i = 0; i < ICONS.length; i++) {
            if (java.util.Objects.equals(ICONS[i], validIcon(icon))) return ICONS[(i + 1) % ICONS.length];
        }
        return null;
    }

    public boolean isRally() {
        return ICON_RALLY.equals(icon);
    }

    public boolean isValid() {
        return name != null && dimension != null;
    }

    /** One or two letters for the map icon. */
    public String initials() {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "?";
        String[] words = n.split("\\s+");
        if (words.length >= 2 && !words[1].isEmpty()) {
            return ("" + words[0].charAt(0) + words[1].charAt(0)).toUpperCase();
        }
        return n.substring(0, 1).toUpperCase();
    }

    public double distanceTo(double px, double py, double pz) {
        double dx = x + 0.5 - px, dy = y + 0.5 - py, dz = z + 0.5 - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
