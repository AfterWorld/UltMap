package com.ultpanda.ultmap.hud;

/**
 * Turns world positions into screen positions for the camera's current view, so labels and
 * lines can be drawn on the HUD exactly over the place they belong in the world.
 *
 * Pure math (no game classes), so it can be tested on its own.
 */
public final class Projector {
    private static final double NEAR = 0.1;

    private final double camX, camY, camZ;
    private final double rx, rz;            // right vector (no vertical part)
    private final double ux, uy, uz;        // up vector
    private final double fx, fy, fz;        // forward vector
    private final double focal;             // pixels per unit at distance 1
    private final double halfW, halfH;

    /**
     * @param yaw   Minecraft yaw in degrees (0 = looking south, 90 = west)
     * @param pitch Minecraft pitch in degrees (positive = looking down)
     * @param fov   vertical field of view in degrees
     */
    public Projector(double camX, double camY, double camZ, float yaw, float pitch, double fov, int screenW, int screenH) {
        this.camX = camX;
        this.camY = camY;
        this.camZ = camZ;
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        fx = -Math.sin(y) * Math.cos(p);
        fy = -Math.sin(p);
        fz = Math.cos(y) * Math.cos(p);
        rx = -Math.cos(y);
        rz = -Math.sin(y);
        // up = right x forward
        ux = -rz * fy;          // ry is 0
        uy = rz * fx - rx * fz;
        uz = rx * fy;
        halfW = screenW / 2.0;
        halfH = screenH / 2.0;
        focal = halfH / Math.tan(Math.toRadians(Math.max(1, Math.min(170, fov))) / 2.0);
    }

    /** Camera-space position: out[0] = right, out[1] = up, out[2] = depth (positive = in front). */
    public void toCamera(double x, double y, double z, double[] out) {
        double dx = x - camX, dy = y - camY, dz = z - camZ;
        out[0] = dx * rx + dz * rz;
        out[1] = dx * ux + dy * uy + dz * uz;
        out[2] = dx * fx + dy * fy + dz * fz;
    }

    /** Screen position of a camera-space point, or false if it is behind the camera. */
    public boolean toScreen(double[] cam, double[] screen) {
        if (cam[2] < NEAR) return false;
        screen[0] = halfW + cam[0] / cam[2] * focal;
        screen[1] = halfH - cam[1] / cam[2] * focal;
        return true;
    }

    /** World to screen in one step. Returns false if the point is behind the camera. */
    public boolean project(double x, double y, double z, double[] screen) {
        double[] cam = new double[3];
        toCamera(x, y, z, cam);
        return toScreen(cam, screen);
    }

    /**
     * Clips a camera-space segment to the part in front of the camera.
     * Returns false if all of it is behind. Modifies a and b in place.
     */
    public static boolean clipNear(double[] a, double[] b) {
        if (a[2] < NEAR && b[2] < NEAR) return false;
        if (a[2] < NEAR) lerpTo(a, b);
        else if (b[2] < NEAR) lerpTo(b, a);
        return true;
    }

    private static void lerpTo(double[] behind, double[] front) {
        double t = (NEAR - behind[2]) / (front[2] - behind[2]);
        for (int i = 0; i < 3; i++) behind[i] = behind[i] + (front[i] - behind[i]) * t;
        behind[2] = NEAR;
    }
}
