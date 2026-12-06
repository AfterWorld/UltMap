package com.ultpanda.ultmap.hud;

/** Compass-bar angles in degrees: 0 = north, 90 = east, clockwise. Pure, so it can be tested on its own. */
public final class CompassMath {
    private CompassMath() {}

    /** Minecraft yaw (0 = south, 90 = west, 180 = north) to a compass heading. */
    public static double heading(double yaw) {
        return floorMod(yaw + 180, 360);
    }

    /** Direction from the viewer to a point dx blocks east and dz blocks south. */
    public static double bearing(double dx, double dz) {
        return floorMod(Math.toDegrees(Math.atan2(dx, -dz)), 360);
    }

    /** How far {@code bearing} is to the right of {@code heading}, in -180..180. */
    public static double relative(double bearing, double heading) {
        return floorMod(bearing - heading + 180, 360) - 180;
    }

    /** "N", "NE", ... for multiples of 45 degrees, otherwise null. */
    public static String label(int degrees) {
        return switch (Math.floorMod(degrees, 360)) {
            case 0 -> "N";
            case 45 -> "NE";
            case 90 -> "E";
            case 135 -> "SE";
            case 180 -> "S";
            case 225 -> "SW";
            case 270 -> "W";
            case 315 -> "NW";
            default -> null;
        };
    }

    private static double floorMod(double v, double m) {
        double r = v % m;
        return r < 0 ? r + m : r;
    }
}
