package com.ultpanda.ultmap.map;

import com.ultpanda.ultmap.zone.SafeZone;

import java.util.ArrayList;
import java.util.List;

/**
 * Paints the map at screen resolution instead of one pixel per block: colors blend softly
 * between blocks and every slope is hill-shaded, so the map no longer looks blocky.
 *
 * Zoomed far out (a texel covers a block or more) it samples blocks directly, which is
 * already smooth at that scale. Each texture gets its own painter so buffers are reused.
 */
public final class SmoothPainter {
    public enum Mask { NONE, ROUND, SQUARE }

    private static final int UNKNOWN_RGB = ChunkColorCache.UNKNOWN & 0xFFFFFF;
    private static final int BORDER_RGB = 0x0E1014;
    private static final int RIM_RGB = 0x3A3F4A;
    private static final float ZONE_TINT = 0.30f;
    private static final int PAD = 3; // extra blocks around the area for blurring and slopes
    /** How soft block-to-block color edges are: 1 = fully blended, higher = crisper. */
    private static final double EDGE_SHARPNESS = 1.0;

    private int[] grid = new int[0];        // shaded RGB per block in the sampled area
    private int[] heights = new int[0];
    private float[] smooth = new float[0];  // heights blurred so slopes shade as hills, not terraces
    private int[] base = new int[0];
    private int[] depths = new int[0];
    private final List<SafeZone> visible = new ArrayList<>();

    /**
     * @param originX  world X at the left edge of texel 0
     * @param originZ  world Z at the top edge of texel 0
     * @param bpt      blocks per texel (below 1 = zoomed in, smooth blending)
     * @param outlines draw zone borders into the texture (the minimap does; the big map draws them as lines)
     */
    public void paint(MapTexture tex, ChunkColorCache cache, List<SafeZone> zones,
                      double originX, double originZ, double bpt, Mask mask, boolean outlines) {
        int w = tex.width(), h = tex.height();
        double maxX = originX + w * bpt, maxZ = originZ + h * bpt;
        visible.clear();
        for (SafeZone z : zones) {
            if (z.maxX() + 2 >= originX && z.minX() - 2 <= maxX && z.maxZ() + 2 >= originZ && z.minZ() - 2 <= maxZ) {
                visible.add(z);
            }
        }

        boolean smooth = bpt < 1;
        int x0 = 0, z0 = 0, gw = 0;
        if (smooth) {
            x0 = (int) Math.floor(originX) - 1;
            z0 = (int) Math.floor(originZ) - 1;
            gw = (int) Math.floor(maxX) + 2 - x0;
            int gh = (int) Math.floor(maxZ) + 2 - z0;
            buildGrid(cache, x0, z0, gw, gh);
        }
        double sharpness = Math.min(EDGE_SHARPNESS, 1 / bpt);
        double outlineHalf = 1.1 * bpt; // about two texels wide

        for (int ty = 0; ty < h; ty++) {
            double wz = originZ + (ty + 0.5) * bpt;
            for (int tx = 0; tx < w; tx++) {
                double alpha = 1;
                boolean border = false;
                double rimMix = 0;
                if (mask != Mask.NONE) {
                    double d = Shading.shapeDistance(tx, ty, w, mask == Mask.ROUND);
                    alpha = Shading.coverage(d);
                    if (alpha <= 0) {
                        tex.set(tx, ty, 0);
                        continue;
                    }
                    double borderW = Math.max(2, w / 80.0);
                    if (d > -borderW) border = true;
                    else if (d > -borderW - 1.2) rimMix = 0.55; // thin light rim inside the dark border
                }

                double wx = originX + (tx + 0.5) * bpt;
                int rgb;
                if (border) {
                    rgb = BORDER_RGB;
                } else {
                    rgb = smooth ? sampleSmooth(wx, wz, x0, z0, gw, sharpness) : sampleCoarse(cache, wx, wz, bpt);
                    for (SafeZone zone : visible) {
                        double zx = wx - 0.5, zz = wz - 0.5; // outline points sit on block centers
                        double m = outlineHalf + 1;
                        if (zx < zone.minX() - m || zx > zone.maxX() + m || zz < zone.minZ() - m || zz > zone.maxZ() + m) continue;
                        if (zone.contains(zx, zz, 0)) rgb = Shading.mix(rgb, zone.color, ZONE_TINT);
                        if (outlines) {
                            double dist = zone.edgeDistance(zx, zz);
                            double cover = Shading.coverage((dist - outlineHalf) / bpt);
                            if (cover > 0) rgb = Shading.mix(rgb, zone.color, cover);
                        }
                    }
                    if (rimMix > 0) rgb = Shading.mix(rgb, RIM_RGB, rimMix);
                }
                int a = (int) Math.round(alpha * 255);
                tex.set(tx, ty, (a << 24) | rgb);
            }
        }
        tex.upload();
    }

    // ------------------------------------------------------------------ zoomed in: blended

    private void buildGrid(ChunkColorCache cache, int x0, int z0, int gw, int gh) {
        int hw = gw + 2 * PAD, hh = gh + 2 * PAD;
        int n = hw * hh;
        if (heights.length < n) {
            heights = new int[n];
            base = new int[n];
            depths = new int[n];
            smooth = new float[n];
        }
        if (grid.length < gw * gh) grid = new int[gw * gh];

        for (int j = 0; j < hh; j++) {
            int wz = z0 - PAD + j;
            for (int i = 0; i < hw; i++) {
                int wx = x0 - PAD + i;
                int k = j * hw + i;
                base[k] = cache.baseRgb(wx, wz);
                heights[k] = cache.height(wx, wz, Integer.MIN_VALUE);
                depths[k] = cache.waterDepth(wx, wz);
            }
        }
        blurHeights(hw, hh);

        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                int k = (j + PAD) * hw + (i + PAD);
                int rgb = base[k];
                if (rgb == 0) {
                    grid[j * gw + i] = UNKNOWN_RGB;
                    continue;
                }
                if (ChunkColorCache.isWater(rgb, depths[k])) {
                    grid[j * gw + i] = Shading.water(rgb, depths[k]);
                    continue;
                }
                // Slopes over two blocks on the blurred heights: continuous hills, no per-block stripes.
                float shade = Shading.hillShade(smooth[k - 2], smooth[k + 2], smooth[k - 2 * hw], smooth[k + 2 * hw], 2);
                grid[j * gw + i] = Shading.applyShade(rgb, shade);
            }
        }
    }

    /** 5x5 binomial blur of the height field (unknown columns borrow their neighbors' heights). */
    private void blurHeights(int hw, int hh) {
        float[] tmp = new float[hw * hh];
        int[] kernel = {1, 4, 6, 4, 1};
        for (int j = 0; j < hh; j++) {
            for (int i = 0; i < hw; i++) {
                float sum = 0, weight = 0;
                for (int d = -2; d <= 2; d++) {
                    int ii = i + d;
                    if (ii < 0 || ii >= hw) continue;
                    int k = j * hw + ii;
                    if (heights[k] == Integer.MIN_VALUE || base[k] == 0) continue;
                    sum += heights[k] * kernel[d + 2];
                    weight += kernel[d + 2];
                }
                tmp[j * hw + i] = weight == 0 ? Float.NaN : sum / weight;
            }
        }
        for (int j = 0; j < hh; j++) {
            for (int i = 0; i < hw; i++) {
                float sum = 0, weight = 0;
                for (int d = -2; d <= 2; d++) {
                    int jj = j + d;
                    if (jj < 0 || jj >= hh) continue;
                    float v = tmp[jj * hw + i];
                    if (Float.isNaN(v)) continue;
                    sum += v * kernel[d + 2];
                    weight += kernel[d + 2];
                }
                smooth[j * hw + i] = weight == 0 ? 64 : sum / weight;
            }
        }
    }

    private int sampleSmooth(double wx, double wz, int x0, int z0, int gw, double sharpness) {
        double gx = wx - 0.5 - x0, gz = wz - 0.5 - z0; // grid cells are centered on blocks
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        double fx = Shading.soften(gx - ix, sharpness), fz = Shading.soften(gz - iz, sharpness);
        int i00 = iz * gw + ix;
        return Shading.bilinear(grid[i00], grid[i00 + 1], grid[i00 + gw], grid[i00 + gw + 1], fx, fz);
    }

    // ------------------------------------------------------------------ zoomed out: sampled

    private static int sampleCoarse(ChunkColorCache cache, double wx, double wz, double bpt) {
        int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
        int rgb = cache.baseRgb(bx, bz);
        if (rgb == 0) return UNKNOWN_RGB;
        int depth = cache.waterDepth(bx, bz);
        if (ChunkColorCache.isWater(rgb, depth)) return Shading.water(rgb, depth);
        int step = Math.max(1, (int) Math.round(bpt));
        int c = cache.height(bx, bz, 0);
        float shade = Shading.hillShade(cache.height(bx - step, bz, c), cache.height(bx + step, bz, c),
                cache.height(bx, bz - step, c), cache.height(bx, bz + step, c), step);
        return Shading.applyShade(rgb, shade);
    }
}
