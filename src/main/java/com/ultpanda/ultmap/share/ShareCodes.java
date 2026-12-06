package com.ultpanda.ultmap.share;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.zone.SafeZone;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Turns waypoints and zones into a short text code (and back), for chat sharing, copy/paste
 * between friends, or a Discord bot.
 *
 * Format: "ultmap1:" + base64url( deflate( JSON ) ). The JSON is
 * {"v":1,"w":[{"n":name,"d":dimension,"x":..,"y":..,"z":..,"c":rgb}],"z":[{"n":..,"d":..,"c":..,"p":[[x,z],...]}]}
 *
 * Codes from other people are untrusted, so decoding enforces strict limits.
 */
public final class ShareCodes {
    public static final String PREFIX = "ultmap1:";
    private static final Pattern FIND = Pattern.compile(Pattern.quote(PREFIX) + "[A-Za-z0-9_-]{8,}");
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}");

    static final int MAX_CODE_CHARS = 100_000;
    static final int MAX_JSON_BYTES = 256 * 1024;
    static final int MAX_ITEMS = 500;
    static final int MAX_POINTS = 256;
    static final int MAX_NAME = 32;
    static final int COORD_LIMIT = 30_000_000;

    private static final Gson GSON = new Gson();

    /** What a code contains. */
    public record Bundle(List<Waypoint> waypoints, List<SafeZone> zones) {
        public int size() {
            return waypoints.size() + zones.size();
        }

        public String describe() {
            List<String> parts = new ArrayList<>();
            if (!waypoints.isEmpty()) parts.add(waypoints.size() == 1 ? "waypoint \"" + waypoints.get(0).name + "\"" : waypoints.size() + " waypoints");
            if (!zones.isEmpty()) parts.add(zones.size() == 1 ? "safe zone \"" + zones.get(0).name + "\"" : zones.size() + " safe zones");
            return String.join(" and ", parts);
        }
    }

    // JSON shapes (short keys keep chat codes small).
    private static final class Root {
        int v = 1;
        List<W> w;
        List<Z> z;
    }

    private static final class W {
        String n, d;
        int x, y, z, c;
        /** Icon ("boss" / "labyrinth"); left out when the waypoint has none, so older codes stay the same. */
        String i;
    }

    private static final class Z {
        String n, d;
        int c;
        int[][] p;
    }

    private ShareCodes() {}

    // ------------------------------------------------------------------ encode

    public static String encode(List<Waypoint> waypoints, List<SafeZone> zones) {
        Root root = new Root();
        if (!waypoints.isEmpty()) {
            root.w = new ArrayList<>();
            for (Waypoint wp : waypoints) {
                W w = new W();
                w.n = wp.name;
                w.d = wp.dimension;
                w.x = wp.x;
                w.y = wp.y;
                w.z = wp.z;
                w.c = wp.color;
                w.i = Waypoint.validIcon(wp.icon);
                root.w.add(w);
            }
        }
        if (!zones.isEmpty()) {
            root.z = new ArrayList<>();
            for (SafeZone zone : zones) {
                Z z = new Z();
                z.n = zone.name;
                z.d = zone.dimension;
                z.c = zone.color;
                z.p = new int[zone.points.size()][];
                for (int i = 0; i < zone.points.size(); i++) {
                    z.p[i] = new int[]{zone.points.get(i).x, zone.points.get(i).z};
                }
                root.z.add(z);
            }
        }
        byte[] json = GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        deflater.setInput(json);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf));
        deflater.end();
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    // ------------------------------------------------------------------ decode

    /** Every code found in a piece of text (a chat message, a pasted block). */
    public static List<String> find(String text) {
        List<String> codes = new ArrayList<>();
        if (text == null || text.length() > MAX_CODE_CHARS * 2) return codes;
        Matcher m = FIND.matcher(text);
        while (m.find()) codes.add(m.group());
        return codes;
    }

    /** @throws IllegalArgumentException with a message a player can understand */
    public static Bundle decode(String code) {
        String trimmed = code == null ? "" : code.trim();
        if (!trimmed.startsWith(PREFIX)) throw new IllegalArgumentException("That isn't an UltMap code (it should start with " + PREFIX + ").");
        if (trimmed.length() > MAX_CODE_CHARS) throw new IllegalArgumentException("That code is too long.");
        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(trimmed.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("That code is damaged. Copy it again.");
        }
        String json = inflate(compressed);
        Root root;
        try {
            root = GSON.fromJson(json, Root.class);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("That code is damaged. Copy it again.");
        }
        if (root == null || root.v != 1) throw new IllegalArgumentException("That code is from a newer UltMap. Update the mod.");

        List<Waypoint> waypoints = new ArrayList<>();
        List<SafeZone> zones = new ArrayList<>();
        int items = (root.w == null ? 0 : root.w.size()) + (root.z == null ? 0 : root.z.size());
        if (items == 0) throw new IllegalArgumentException("That code is empty.");
        if (items > MAX_ITEMS) throw new IllegalArgumentException("That code has too many items (max " + MAX_ITEMS + ").");

        if (root.w != null) {
            for (W w : root.w) {
                if (w == null || !validDimension(w.d) || !validCoord(w.x) || !validCoord(w.z) || Math.abs(w.y) > 4096) continue;
                Waypoint wp = new Waypoint();
                wp.name = cleanName(w.n, "Waypoint");
                wp.dimension = w.d;
                wp.x = w.x;
                wp.y = w.y;
                wp.z = w.z;
                wp.color = validColor(w.c);
                wp.icon = Waypoint.validIcon(w.i);
                waypoints.add(wp);
            }
        }
        if (root.z != null) {
            for (Z z : root.z) {
                if (z == null || !validDimension(z.d) || z.p == null || z.p.length < 3 || z.p.length > MAX_POINTS) continue;
                SafeZone zone = new SafeZone();
                zone.name = cleanName(z.n, "Safe Zone");
                zone.dimension = z.d;
                zone.color = validColor(z.c);
                zone.points = new ArrayList<>();
                boolean ok = true;
                for (int[] p : z.p) {
                    if (p == null || p.length != 2 || !validCoord(p[0]) || !validCoord(p[1])) {
                        ok = false;
                        break;
                    }
                    zone.points.add(new SafeZone.Point(p[0], p[1]));
                }
                if (ok) zones.add(zone);
            }
        }
        if (waypoints.isEmpty() && zones.isEmpty()) throw new IllegalArgumentException("Nothing in that code could be used.");
        return new Bundle(waypoints, zones);
    }

    private static String inflate(byte[] data) {
        Inflater inflater = new Inflater(true);
        inflater.setInput(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try {
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IllegalArgumentException("That code is damaged. Copy it again.");
                }
                out.write(buf, 0, n);
                if (out.size() > MAX_JSON_BYTES) throw new IllegalArgumentException("That code is too big.");
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("That code is damaged. Copy it again.");
        } finally {
            inflater.end();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /** Names from other people: no formatting codes or control characters, limited length. */
    static String cleanName(String raw, String fallback) {
        if (raw == null) return fallback;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length() && sb.length() < MAX_NAME; i++) {
            char c = raw.charAt(i);
            if (c == '§') { // Minecraft formatting code marker: skip it and its code letter
                i++;
                continue;
            }
            if (Character.isISOControl(c)) continue;
            sb.append(c);
        }
        String s = sb.toString().trim();
        return s.isEmpty() ? fallback : s;
    }

    private static boolean validDimension(String d) {
        return d != null && DIMENSION.matcher(d).matches();
    }

    private static boolean validCoord(int v) {
        return Math.abs(v) <= COORD_LIMIT;
    }

    private static int validColor(int rgb) {
        return Palette.RGB[Palette.indexOf(rgb)];
    }
}
