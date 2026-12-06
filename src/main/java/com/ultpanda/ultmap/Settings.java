package com.ultpanda.ultmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Player settings, changed in the Y menu's Settings tab and stored as JSON in config/ultmap/settings.json.
 * Missing or broken files fall back to defaults instead of crashing.
 */
public final class Settings {
    public enum Corner {
        TOP_RIGHT("Top Right"), TOP_LEFT("Top Left"), BOTTOM_RIGHT("Bottom Right"), BOTTOM_LEFT("Bottom Left");

        public final String label;

        Corner(String label) {
            this.label = label;
        }

        public Corner next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    public enum Shape {
        ROUND("Round"), SQUARE("Square");

        public final String label;

        Shape(String label) {
            this.label = label;
        }

        public Shape next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    public enum Quality {
        HIGH("High", 1.0), BALANCED("Balanced", 0.75), PERFORMANCE("Performance", 0.5);

        public final String label;
        /** Fraction of the screen's real pixels the minimap is painted at. */
        public final double scale;

        Quality(String label, double scale) {
            this.label = label;
            this.scale = scale;
        }

        public Quality next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** How many blocks the minimap shows edge to edge, per zoom step (Z goes through them in this order). */
    public static final int[] ZOOM_BLOCKS = {512, 256, 128, 64, 32};
    /** The zoom steps of settings files from before 0.6, where zoomIndex pointed into this list. */
    private static final int[] OLD_ZOOM_BLOCKS = {128, 64, 32};
    /** Choices for the "player nearby" alert, in blocks; 0 = off. */
    public static final int[] NEARBY_ALERT_CHOICES = {0, 25, 50, 100, 200};
    public static final int MIN_SIZE = 60, MAX_SIZE = 200;

    // Minimap
    public boolean enabled = true;
    public Shape shape = Shape.ROUND;
    public Quality quality = Quality.BALANCED;
    /**
     * Where the minimap sits: 0 = left/top edge of the screen, 1 = right/bottom edge.
     * Set by dragging it in Settings > Move Minimap. -1 means "not set yet" (older settings file).
     */
    public double posX = -1, posY = -1;
    /** Only read from older settings files, then converted to posX/posY. */
    public Corner corner;
    /** Minimap size in GUI pixels (scales with Minecraft's GUI scale). */
    public int size = 100;
    /** Blocks shown edge to edge; always one of ZOOM_BLOCKS. */
    public int zoomBlocks = 64;
    /** Only read from older settings files, then converted to zoomBlocks. */
    public Integer zoomIndex;
    public boolean showCoords = true;
    public boolean showBiome = true;
    public boolean showZoneStatus = true;

    // Big map
    public boolean mapChunkGrid = false;

    // Friends' web map (see webmap/README.md). Off until set up in Y > Settings > Web map.
    public boolean webMapEnabled = false;
    public String webMapUrl = "https://map.opcdiscord.com";
    public String webMapToken = "";
    /** Uploads only happen while connected to this server (set with "Use this server"). */
    public String webMapServer = "";
    public boolean webMapUploadExploration = true;
    /** Opt-in: show my live position to friends on the web map. */
    public boolean webMapSharePosition = false;

    // Players and waypoints
    public boolean showPlayers = true;
    public boolean showPlayerNames = true;
    /** Adds how far away each player is to their name label ("Steve 42m"). */
    public boolean showPlayerDistance = true;
    /** Popup (and sound, if alert sounds are on) when another player comes this close; 0 = off. */
    public int nearbyAlertBlocks = 50;
    public boolean showWaypoints = true;
    public boolean waypointLabelsInWorld = true;

    // Deaths
    public boolean deathWaypoints = true;
    public int deathWaypointsKept = 3;

    // Safe zones
    public boolean zoneArrows = true;
    public boolean zoneBordersInWorld = true;
    public boolean zoneSound = true;
    public boolean zoneChatMessage = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Settings instance = new Settings().sanitized();

    public static void reset() {
        instance = new Settings().sanitized();
        save();
    }

    public static Settings get() {
        return instance;
    }

    public int zoomBlocks() {
        return zoomBlocks;
    }

    /** Next zoom step (wraps around), as the Z key and the Settings button do. */
    public void cycleZoom() {
        zoomBlocks = ZOOM_BLOCKS[(indexOf(ZOOM_BLOCKS, zoomBlocks) + 1) % ZOOM_BLOCKS.length];
    }

    public void cycleNearbyAlert() {
        nearbyAlertBlocks = NEARBY_ALERT_CHOICES[(indexOf(NEARBY_ALERT_CHOICES, nearbyAlertBlocks) + 1) % NEARBY_ALERT_CHOICES.length];
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return 0;
    }

    /** The allowed value nearest to {@code value}. */
    static int nearest(int[] values, int value) {
        int best = values[0];
        for (int v : values) if (Math.abs(v - value) < Math.abs(best - value)) best = v;
        return best;
    }

    static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve(UltMap.MODID).resolve("settings.json");
    }

    public static void load() {
        Path file = file();
        try {
            if (Files.exists(file)) {
                Settings loaded = GSON.fromJson(Files.readString(file), Settings.class);
                if (loaded != null) {
                    instance = loaded.sanitized();
                }
            }
        } catch (Exception e) {
            UltMap.LOGGER.warn("Could not read {}, using defaults", file, e);
        }
        save();
    }

    public static void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(instance));
        } catch (IOException e) {
            UltMap.LOGGER.warn("Could not save {}", file, e);
        }
    }

    private Settings sanitized() {
        if (shape == null) shape = Shape.ROUND;
        if (quality == null) quality = Quality.BALANCED;
        if (posX < 0 || posY < 0) {
            Corner c = corner == null ? Corner.TOP_RIGHT : corner;
            posX = c == Corner.TOP_LEFT || c == Corner.BOTTOM_LEFT ? 0 : 1;
            posY = c == Corner.TOP_LEFT || c == Corner.TOP_RIGHT ? 0 : 1;
        }
        corner = null;
        posX = Math.max(0, Math.min(1, posX));
        posY = Math.max(0, Math.min(1, posY));
        deathWaypointsKept = Math.max(1, Math.min(10, deathWaypointsKept));
        size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
        if (zoomIndex != null) zoomBlocks = OLD_ZOOM_BLOCKS[Math.floorMod(zoomIndex, OLD_ZOOM_BLOCKS.length)];
        zoomIndex = null;
        zoomBlocks = nearest(ZOOM_BLOCKS, zoomBlocks);
        nearbyAlertBlocks = Math.max(0, Math.min(1000, nearbyAlertBlocks)); // any value typed into the file is fine
        return this;
    }
}
