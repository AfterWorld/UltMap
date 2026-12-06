package com.ultpanda.ultmap.data;

/** The small set of colors zones and waypoints can use, so players pick from clear choices instead of hex codes. */
public final class Palette {
    public static final String[] NAMES = {"Green", "Blue", "Yellow", "Purple", "Red", "White", "Orange", "Cyan"};
    public static final int[] RGB = {0x4CDB5A, 0x42A5F5, 0xFFE24A, 0xB65CFF, 0xFF5252, 0xF2F2F2, 0xFF9A3C, 0x3CE6E6};
    public static final int DEFAULT = RGB[0];

    private Palette() {}

    public static int indexOf(int rgb) {
        for (int i = 0; i < RGB.length; i++) if (RGB[i] == (rgb & 0xFFFFFF)) return i;
        return 0;
    }

    public static String nameOf(int rgb) {
        return NAMES[indexOf(rgb)];
    }

    public static int next(int rgb) {
        return RGB[(indexOf(rgb) + 1) % RGB.length];
    }

    /** A different color each time, so new waypoints are easy to tell apart. */
    public static int byIndex(int i) {
        return RGB[Math.floorMod(i, RGB.length)];
    }
}
