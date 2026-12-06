package com.ultpanda.ultmap.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads waypoints other map mods saved on this computer, so switching to UltMap keeps them:
 * <ul>
 *   <li>SAO: {@code saomod/maps/waypoints/server-<ip>_<port>/<id>/<id>/<namespace>/<dimension>/waypoints.json}</li>
 *   <li>Xaero's Minimap: {@code xaero/minimap/Multiplayer_<ip>/dim%<namespace>$<path>/mw*.txt}</li>
 * </ul>
 * Only the player's own local files are read, nothing from the server. The files are still treated as
 * untrusted input: sizes, counts, names, coordinates and dimension ids are all checked.
 * The parsing methods take plain text so they can be tested without the game.
 */
public final class ExternalWaypoints {
    static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    static final int MAX_WAYPOINTS = 2000, MAX_NAME = 32, COORD_LIMIT = 30_000_000;
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}");
    /** Minecraft's 16 chat colors, the palette Xaero's waypoint colors index into. */
    private static final int[] XAERO_COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private ExternalWaypoints() {}

    // ------------------------------------------------------------------ finding the files

    /** SAO's waypoints for this server (host as in the server list, port), from every profile folder under it. */
    public static List<Waypoint> readSao(Path gameDir, String host, int port) throws IOException {
        Path root = gameDir.resolve("saomod").resolve("maps").resolve("waypoints");
        Path server = pickServerFolder(root, "server-" + host + "_" + port, "server-" + host + "_", "server-");
        List<Waypoint> out = new ArrayList<>();
        if (server == null) return out;
        try (Stream<Path> files = Files.find(server, 6, (p, a) -> a.isRegularFile() && p.getFileName().toString().equals("waypoints.json"))) {
            for (Path file : files.toList()) {
                // .../<namespace>/<dimension>/waypoints.json
                Path dimDir = file.getParent();
                if (dimDir == null || dimDir.getParent() == null) continue;
                String dimension = dimDir.getParent().getFileName() + ":" + dimDir.getFileName();
                out.addAll(parseSao(readSmall(file), dimension));
                if (out.size() >= MAX_WAYPOINTS) break;
            }
        }
        return cap(out);
    }

    /** Xaero's waypoints for this server. */
    public static List<Waypoint> readXaero(Path gameDir, String host, int port) throws IOException {
        Path root = gameDir.resolve("xaero").resolve("minimap");
        Path server = pickServerFolder(root, "Multiplayer_" + host + "_" + port, "Multiplayer_" + host, "Multiplayer_");
        List<Waypoint> out = new ArrayList<>();
        if (server == null) return out;
        try (Stream<Path> dims = Files.list(server)) {
            for (Path dimDir : dims.filter(Files::isDirectory).toList()) {
                String dimension = xaeroDimension(dimDir.getFileName().toString());
                if (dimension == null) continue;
                try (Stream<Path> files = Files.list(dimDir)) {
                    for (Path file : files.toList()) {
                        String name = file.getFileName().toString();
                        if (!name.startsWith("mw") || !name.endsWith(".txt") || !Files.isRegularFile(file)) continue;
                        out.addAll(parseXaero(readSmall(file), dimension));
                    }
                }
                if (out.size() >= MAX_WAYPOINTS) break;
            }
        }
        return cap(out);
    }

    /**
     * The folder for this server: an exact name, else one starting with the host, else the only server folder
     * there is. Several candidates and no match means we can't tell which server it is: null.
     */
    static Path pickServerFolder(Path root, String exact, String hostPrefix, String anyPrefix) throws IOException {
        if (!Files.isDirectory(root)) return null;
        List<Path> all;
        try (Stream<Path> s = Files.list(root)) {
            all = s.filter(Files::isDirectory).filter(p -> p.getFileName().toString().startsWith(anyPrefix)).toList();
        }
        for (Path p : all) if (p.getFileName().toString().equalsIgnoreCase(exact)) return p;
        Path match = null;
        for (Path p : all) {
            String n = p.getFileName().toString();
            if (n.equalsIgnoreCase(hostPrefix) || n.toLowerCase(Locale.ROOT).startsWith(hostPrefix.toLowerCase(Locale.ROOT))) {
                if (match != null) return null;
                match = p;
            }
        }
        if (match != null) return match;
        return all.size() == 1 ? all.get(0) : null;
    }

    private static String readSmall(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE_BYTES) return "";
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static List<Waypoint> cap(List<Waypoint> list) {
        return list.size() > MAX_WAYPOINTS ? new ArrayList<>(list.subList(0, MAX_WAYPOINTS)) : list;
    }

    // ------------------------------------------------------------------ parsing (pure)

    /** SAO's JSON: [{"x":..,"y":..,"z":..,"name":..,"color":RGB,"onMap":..,"onMinimap":..}, ...]. Bad entries are skipped. */
    static List<Waypoint> parseSao(String json, String dimension) {
        List<Waypoint> out = new ArrayList<>();
        if (!validDimension(dimension) || json == null || json.isBlank()) return out;
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException e) {
            return out;
        }
        if (!root.isJsonArray()) return out;
        JsonArray array = root.getAsJsonArray();
        for (JsonElement e : array) {
            if (out.size() >= MAX_WAYPOINTS) break;
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            try {
                Integer x = coord(o.get("x")), y = coord(o.get("y")), z = coord(o.get("z"));
                if (x == null || y == null || z == null) continue;
                Waypoint w = new Waypoint();
                w.name = cleanName(o.has("name") ? o.get("name").getAsString() : null);
                w.dimension = dimension;
                w.x = x;
                w.y = y;
                w.z = z;
                w.color = o.has("color") ? o.get("color").getAsInt() & 0xFFFFFF : 0x68D8EE;
                boolean onMap = !o.has("onMap") || o.get("onMap").getAsBoolean();
                boolean onMinimap = !o.has("onMinimap") || o.get("onMinimap").getAsBoolean();
                w.hidden = !onMap && !onMinimap;
                out.add(w);
            } catch (RuntimeException ignored) {
                // wrong types in one entry: skip just that one
            }
        }
        return out;
    }

    /**
     * Xaero's text format, one per line: {@code waypoint:name:initials:x:y:z:color:disabled:type:...}.
     * A ':' inside a name is written as "§§"; y can be "~" (unknown). Death points (type 1) are skipped.
     */
    static List<Waypoint> parseXaero(String text, String dimension) {
        List<Waypoint> out = new ArrayList<>();
        if (!validDimension(dimension) || text == null) return out;
        for (String line : text.split("\\R")) {
            if (out.size() >= MAX_WAYPOINTS) break;
            if (!line.startsWith("waypoint:")) continue;
            String[] f = line.split(":", -1);
            if (f.length < 9) continue;
            try {
                if (f[8].trim().equals("1")) continue; // death point
                int x = Integer.parseInt(f[3].trim()), z = Integer.parseInt(f[5].trim());
                int y = f[4].trim().equals("~") ? 64 : Integer.parseInt(f[4].trim());
                if (!validCoord(x) || !validCoord(y) || !validCoord(z)) continue;
                int colorIndex = Integer.parseInt(f[6].trim());
                Waypoint w = new Waypoint();
                w.name = cleanName(f[1].replace("§§", ":"));
                w.dimension = dimension;
                w.x = x;
                w.y = y;
                w.z = z;
                w.color = XAERO_COLORS[Math.floorMod(colorIndex, XAERO_COLORS.length)];
                w.hidden = f[7].trim().equals("true");
                out.add(w);
            } catch (RuntimeException ignored) {
                // malformed line: skip it
            }
        }
        return out;
    }

    /** "dim%0" → overworld, "dim%-1" → nether, "dim%1" → end, "dim%saomod$floor_3" → saomod:floor_3. */
    static String xaeroDimension(String folder) {
        if (!folder.startsWith("dim%")) return null;
        String id = folder.substring(4);
        String dim = switch (id) {
            case "0" -> "minecraft:overworld";
            case "-1" -> "minecraft:the_nether";
            case "1" -> "minecraft:the_end";
            default -> id.replaceFirst("\\$", ":").replace('$', '/');
        };
        return validDimension(dim) ? dim : null;
    }

    static String cleanName(String raw) {
        if (raw == null) return "Waypoint";
        StringBuilder sb = new StringBuilder();
        raw.codePoints().filter(c -> !Character.isISOControl(c) && c != '§').forEach(sb::appendCodePoint);
        String n = sb.toString().trim();
        if (n.length() > MAX_NAME) n = n.substring(0, MAX_NAME).trim();
        return n.isEmpty() ? "Waypoint" : n;
    }

    private static Integer coord(JsonElement e) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return null;
        double d = e.getAsDouble();
        if (Double.isNaN(d) || Math.abs(d) > COORD_LIMIT) return null;
        return (int) Math.floor(d);
    }

    private static boolean validCoord(int v) {
        return Math.abs(v) <= COORD_LIMIT;
    }

    static boolean validDimension(String d) {
        return d != null && DIMENSION.matcher(d).matches();
    }
}
