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
