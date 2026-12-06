package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.Settings;

/**
 * Where the minimap and its info lines go on screen. Position is stored as 0..1 fractions of the
 * free space, so the minimap stays in the same relative spot at any window size or GUI scale.
 */
public record MinimapLayout(int x, int y, int size, int infoHeight, int minX, int maxX, int minY, int maxY) {
    private static final int MARGIN = 6;
    /** Room for the W/E letters that stick out of the sides and the N on top. */
    private static final int SIDE_PAD = 5, TOP_PAD = 6;

    public static MinimapLayout compute(int screenW, int screenH, Settings s) {
        int size = s.size;
        int lines = (s.showCoords ? 1 : 0) + (s.showBiome ? 1 : 0) + (s.showZoneStatus ? 1 : 0);
        int infoHeight = lines * (Draw.LINE_H + 1) + 4;

        int minX = MARGIN + SIDE_PAD;
        int maxX = Math.max(minX, screenW - MARGIN - SIDE_PAD - size);
        int minY = MARGIN + TOP_PAD;
        int maxY = Math.max(minY, screenH - MARGIN - size - infoHeight);
        int x = minX + (int) Math.round(s.posX * (maxX - minX));
        int y = minY + (int) Math.round(s.posY * (maxY - minY));
        return new MinimapLayout(x, y, size, infoHeight, minX, maxX, minY, maxY);
    }

    /** Converts a dragged top-left position back into the stored 0..1 fractions. */
    public double[] toFractions(int newX, int newY) {
        double fx = maxX == minX ? 0 : (newX - minX) / (double) (maxX - minX);
        double fy = maxY == minY ? 0 : (newY - minY) / (double) (maxY - minY);
        return new double[]{Math.max(0, Math.min(1, fx)), Math.max(0, Math.min(1, fy))};
    }

    /** True if the point is on the minimap or its info lines (used to grab it when moving it). */
    public boolean contains(double mx, double my) {
        return mx >= x - SIDE_PAD && mx <= x + size + SIDE_PAD && my >= y - TOP_PAD && my <= y + size + infoHeight;
    }
}
