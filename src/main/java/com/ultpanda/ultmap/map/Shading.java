package com.ultpanda.ultmap.map;

/**
 * Pure math for the smooth renderer: hill shading, soft block edges and the minimap's
 * round / rounded-square outline. No game classes, so it can be tested on its own.
 */
public final class Shading {
    // Light comes from the north-west and above, the classic map-making convention.
    private static final double LX, LY, LZ;
    private static final double FLAT;

    static {
        double x = -1, y = 1.6, z = -1;
        double len = Math.sqrt(x * x + y * y + z * z);
        LX = x / len;
        LY = y / len;
        LZ = z / len;
        FLAT = LY; // dot(normal, light) for flat ground
    }

    private Shading() {}

    /**
     * Brightness multiplier for a land column from its neighbors' heights (step = blocks between samples).
     * Flat ground is 1.0; slopes facing the light get brighter, slopes facing away darker.
     */
    public static float hillShade(double west, double east, double north, double south, double step) {
        double dx = (east - west) / (2 * step);
        double dz = (south - north) / (2 * step);
        double nx = -dx, ny = 1, nz = -dz;
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        double dot = (nx * LX + ny * LY + nz * LZ) / len;
        double shade = 1.0 + (dot - FLAT) * 1.5;
        return (float) Math.max(0.55, Math.min(1.3, shade));
    }

    /** Water gets darker the deeper it is. */
    public static float waterShade(int depth) {
        return (float) (1.08 - Math.min(depth, 12) * 0.035);
    }

    /** Vanilla's default water tint, used when a column has no biome color stored. */
    private static final int DEFAULT_WATER = 0x3F76E4;
    /** The map palette's pure blue: what water looked like before biome colors. */
    private static final int PALETTE_WATER = 0x4040FF;

    /**
     * Water color from its biome tint, lighter in the shallows and darker in deep water.
     * @param raw the stored water value (see {@link #depthOf})
     */
    public static int water(int rgb, int raw) {
        int base = rgb == PALETTE_WATER || rgb == 0 ? DEFAULT_WATER : rgb;
        double t = Math.min(depthOf(raw), 12) / 12.0;
        int shallow = mix(base, 0xFFFFFF, 0.12);
        int deep = applyShade(base, 0.42f);
        return mix(shallow, deep, Math.pow(t, 0.8));
    }

    /** Water blocks below the surface (stored values are 1 + depth, 0 = not water). */
    public static int depthOf(int raw) {
        return Math.max(0, raw - 1);
    }

    /**
     * Grass, leaves and other biome-tinted blocks: the game's tint, darkened a little to match the
     * texture underneath, blended with the block's map color so the palette stays consistent.
     */
    public static int tintedLand(int mapRgb, int tint) {
        return mix(mapRgb, applyShade(tint, 0.86f), 0.8);
    }

    public static int applyShade(int rgb, float shade) {
        int r = clamp255((int) (((rgb >> 16) & 0xFF) * shade));
        int g = clamp255((int) (((rgb >> 8) & 0xFF) * shade));
        int b = clamp255((int) ((rgb & 0xFF) * shade));
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Narrows the blend between two blocks so edges are soft but not blurry.
     * {@code sharpness} 1 = plain linear blend; higher = crisper edge.
     */
    public static double soften(double t, double sharpness) {
        double v = (t - 0.5) * sharpness + 0.5;
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** Bilinear blend of four RGB colors. */
    public static int bilinear(int c00, int c10, int c01, int c11, double fx, double fz) {
        int r = mix2(c00 >> 16 & 0xFF, c10 >> 16 & 0xFF, c01 >> 16 & 0xFF, c11 >> 16 & 0xFF, fx, fz);
        int g = mix2(c00 >> 8 & 0xFF, c10 >> 8 & 0xFF, c01 >> 8 & 0xFF, c11 >> 8 & 0xFF, fx, fz);
        int b = mix2(c00 & 0xFF, c10 & 0xFF, c01 & 0xFF, c11 & 0xFF, fx, fz);
        return (r << 16) | (g << 8) | b;
    }

    private static int mix2(int a, int b, int c, int d, double fx, double fz) {
        double top = a + (b - a) * fx, bottom = c + (d - c) * fx;
        return clamp255((int) Math.round(top + (bottom - top) * fz));
    }

    public static int mix(int rgbA, int rgbB, double amount) {
        int r = (int) Math.round((rgbA >> 16 & 0xFF) * (1 - amount) + (rgbB >> 16 & 0xFF) * amount);
        int g = (int) Math.round((rgbA >> 8 & 0xFF) * (1 - amount) + (rgbB >> 8 & 0xFF) * amount);
        int b = (int) Math.round((rgbA & 0xFF) * (1 - amount) + (rgbB & 0xFF) * amount);
        return (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    /**
     * Signed distance (in texels) from a texel center to the edge of the minimap shape.
     * Negative = inside. {@code round} = circle, otherwise a square with rounded corners.
     */
    public static double shapeDistance(int tx, int ty, int res, boolean round) {
        double c = res / 2.0;
        double px = tx + 0.5 - c, py = ty + 0.5 - c;
        double half = c - 0.5;
        if (round) return Math.sqrt(px * px + py * py) - half;
        double corner = Math.max(2, res * 0.06);
        double qx = Math.abs(px) - (half - corner), qy = Math.abs(py) - (half - corner);
        double outside = Math.sqrt(Math.max(qx, 0) * Math.max(qx, 0) + Math.max(qy, 0) * Math.max(qy, 0));
        return outside + Math.min(Math.max(qx, qy), 0) - corner;
    }

    /** Opacity for a pixel at signed distance d from the shape edge (1-pixel anti-aliasing). */
    public static double coverage(double d) {
        return d <= -0.5 ? 1 : d >= 0.5 ? 0 : 0.5 - d;
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : v > 255 ? 255 : v;
    }
}
