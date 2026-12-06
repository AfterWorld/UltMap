package com.ultpanda.ultmap.zone;

import java.util.ArrayList;
import java.util.List;

/**
 * A named area the player outlined on the map. The outline is a polygon of block positions
 * (x, z) in one dimension. Purely a personal marker: it changes nothing in the game itself.
 */
public final class SafeZone {
    public static final class Point {
        public int x, z;

        public Point() {}

        public Point(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    public String name = "Safe Zone";
    public String dimension = "minecraft:overworld";
    public int color = com.ultpanda.ultmap.data.Palette.DEFAULT;
    public List<Point> points = new ArrayList<>();
    /** Shown on the friends' web map. */
    public boolean web;

    private transient int minX, minZ, maxX, maxZ;
    private transient boolean boundsReady;

    public boolean isValid() {
        return points != null && points.size() >= 3 && name != null && dimension != null;
    }

    public void invalidateBounds() {
        boundsReady = false;
    }

    private void computeBounds() {
        minX = minZ = Integer.MAX_VALUE;
        maxX = maxZ = Integer.MIN_VALUE;
        for (Point p : points) {
            minX = Math.min(minX, p.x);
            maxX = Math.max(maxX, p.x);
            minZ = Math.min(minZ, p.z);
            maxZ = Math.max(maxZ, p.z);
        }
        boundsReady = true;
    }

    public int minX() { if (!boundsReady) computeBounds(); return minX; }
    public int maxX() { if (!boundsReady) computeBounds(); return maxX; }
    public int minZ() { if (!boundsReady) computeBounds(); return minZ; }
    public int maxZ() { if (!boundsReady) computeBounds(); return maxZ; }

    /** True if the block at (bx, bz) is inside the outline or on its edge. */
    public boolean containsBlock(int bx, int bz) {
        return contains(bx, bz, 0.5);
    }

    /**
     * True if the point is inside the outline, or within {@code edgeTolerance} blocks of an edge.
     * Coordinates use the same grid as the outline points (block positions).
     */
    public boolean contains(double x, double z, double edgeTolerance) {
        if (!isValid()) return false;
        if (x < minX() - edgeTolerance || x > maxX() + edgeTolerance
                || z < minZ() - edgeTolerance || z > maxZ() + edgeTolerance) {
            return false;
        }
        boolean inside = false;
        int n = points.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            Point a = points.get(i), b = points.get(j);
            if ((a.z > z) != (b.z > z)) {
                double crossX = (b.x - a.x) * (z - a.z) / (double) (b.z - a.z) + a.x;
                if (x < crossX) inside = !inside;
            }
            if (edgeTolerance > 0 && distanceToSegment(x, z, a, b) <= edgeTolerance) return true;
        }
        return inside;
    }

    /** Shortest distance from (x, z) to the outline. */
    public double edgeDistance(double x, double z) {
        double best = Double.MAX_VALUE;
        int n = points.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            best = Math.min(best, distanceToSegment(x, z, points.get(i), points.get(j)));
        }
        return best;
    }

    private static double distanceToSegment(double px, double pz, Point a, Point b) {
        double dx = b.x - a.x, dz = b.z - a.z;
        double lenSq = dx * dx + dz * dz;
        double t = lenSq == 0 ? 0 : ((px - a.x) * dx + (pz - a.z) * dz) / lenSq;
        t = Math.max(0, Math.min(1, t));
        double cx = a.x + t * dx - px, cz = a.z + t * dz - pz;
        return Math.sqrt(cx * cx + cz * cz);
    }

    /**
     * The point on the zone's outline closest to (x, z), in the outline's grid (block positions).
     * Used to point arrows at zones that are off the minimap.
     */
    public double[] nearestPoint(double x, double z) {
        double bestX = x, bestZ = z, best = Double.MAX_VALUE;
        int n = points.size();
        for (int i = 0; i < n; i++) {
            Point a = points.get(i), b = points.get((i + 1) % n);
            double dx = b.x - a.x, dz = b.z - a.z;
            double lenSq = dx * dx + dz * dz;
            double t = lenSq == 0 ? 0 : ((x - a.x) * dx + (z - a.z) * dz) / lenSq;
            t = Math.max(0, Math.min(1, t));
            double cx = a.x + t * dx, cz = a.z + t * dz;
            double d = (cx - x) * (cx - x) + (cz - z) * (cz - z);
            if (d < best) {
                best = d;
                bestX = cx;
                bestZ = cz;
            }
        }
        return new double[]{bestX, bestZ};
    }

    /** A deep copy of the outline, for editing without touching the saved zone until "Save". */
    public java.util.List<Point> copyPoints() {
        java.util.List<Point> out = new ArrayList<>();
        for (Point p : points) out.add(new Point(p.x, p.z));
        return out;
    }

    /** Average of the outline points, used to place the zone's name label. */
    public double[] center() {
        double sx = 0, sz = 0;
        for (Point p : points) {
            sx += p.x;
            sz += p.z;
        }
        return new double[]{sx / points.size() + 0.5, sz / points.size() + 0.5};
    }
}
