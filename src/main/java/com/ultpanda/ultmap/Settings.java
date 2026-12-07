package com.ultpanda.ultmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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

    /** Classic = the plain square/round minimap; SAO = round minimap with a glowing ring and SAO-style toasts. */
    public enum HudStyle {
        CLASSIC("Classic"), SAO("SAO");

        public final String label;

        HudStyle(String label) {
            this.label = label;
        }
    }

    /** How other players are drawn on the maps. */
    public enum PlayerIcons {
        HEADS("Heads"), DOTS("Dots");

        public final String label;

        PlayerIcons(String label) {
            this.label = label;
        }
    }

    /** Which NPCs the maps show (see npc/Npcs.java). */
    public enum NpcFilter {
        ALL("All"), QUEST("Quest only"), OFF("OFF");

        public final String label;

        NpcFilter(String label) {
            this.label = label;
        }

        public NpcFilter next() {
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
    /** "Party alerts" choices: warn when a party member's health drops to this percent (0 = alerts off). */
    public static final int[] PARTY_ALERT_CHOICES = {0, 25, 40, 50};
    public static final int MIN_SIZE = 60, MAX_SIZE = 200;
    /** Floor bosses of the SAO mod (floors 13-30); more can be added with "Boss = mob I'm aiming at". */
    public static final List<String> DEFAULT_BOSS_ENTITIES = List.of(
            "saomod:rime_archivist", "saomod:glass_archon", "saomod:abyssal_bellkeeper", "saomod:gilded_leviathan",
            "saomod:sunken_cantor", "saomod:ashen_matriarch", "saomod:frost_oracle", "saomod:velvet_regent",
            "saomod:clockwork_seraph", "saomod:cinder_emperor", "saomod:mirror_warden", "saomod:pale_herald",
            "saomod:amber_colossus", "saomod:twilight_inquisitor", "saomod:star_eater");
    /** At most this many boss ids, each at most 64 characters. */
    static final int MAX_PATTERNS = 48;

    // Minimap
    public boolean enabled = true;
    public Shape shape = Shape.ROUND;
    public HudStyle hudStyle = HudStyle.CLASSIC;
    /** Strip across the top of the screen with headings, waypoints and party members. */
    public boolean compassBar = false;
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
    public PlayerIcons playerIcons = PlayerIcons.HEADS;
    public boolean showPlayerNames = true;
    /** Adds how far away each player is to their name label ("Steve 42m"). */
    public boolean showPlayerDistance = true;
    /** Popup (and sound, if alert sounds are on) when another player comes this close; 0 = off. */
    public int nearbyAlertBlocks = 50;
    public boolean showWaypoints = true;
    /** NPCs (player-shaped non-players, like SAO's town NPCs) on both maps: all, only quest givers, or none. */
    public NpcFilter npcFilter = NpcFilter.ALL;
    /** NPC kinds (entity ids) marked with "Mark quest NPC"; every NPC of such a kind shows as a quest giver. */
    public List<String> questNpcEntities = new ArrayList<>();
    public boolean waypointLabelsInWorld = true;

    // Party (see party/Party.java)
    /** Players on your scoreboard team count as party, if the team is party-sized (8 or fewer). */
    public boolean partyFromTeams = true;
    /** Ignore waypoints and zones shared in chat by anyone outside your party. */
    public boolean sharesFromPartyOnly = false;
    /**
     * Optional party chat command without the slash, e.g. "p" or "party chat". When set, "Send to party"
     * sends one message with it instead of whispering each member. Only editable in settings.json.
     */
    public String partyChatCommand = "";
    /** Party members' heads and dots are tinted by their health (green, yellow, red) instead of plain green. */
    public boolean partyHealthColors = true;
    /**
     * Toast when a party member's health drops to this percent, goes down, comes online or goes offline.
     * 0 = off. Uses only what the game already has: loaded players' health and the tab list.
     */
    public int partyAlertPercent = 25;
    /** Party panel on the left of the screen (see hud/PartyPanel.java), and which parts it shows. */
    public boolean partyPanel = true;
    /**
     * With the SAO mod loaded, SAO's own party list (HP bars, direction markers) already covers this, so the
     * panel is off unless switched on here. Separate from {@link #partyPanel} so that choice survives either way.
     */
    public boolean partyPanelWithSao = false;
    /** One-time SAO layout tweak done (minimap moved below SAO's quest tracker). */
    public boolean saoLayoutDone = false;
    public boolean partyPanelHealth = true;
    public boolean partyPanelDistance = true;
    public boolean partyPanelArrows = true;

    /**
     * SAO boss markers: a "Boss Room" waypoint drops where you first see a boss (one of these entity ids),
     * or where a boss bar appears while you are in a labyrinth.
     */
    public boolean autoMarkBossRooms = true;
    public List<String> bossEntities = new ArrayList<>(DEFAULT_BOSS_ENTITIES);
    /**
     * Server safe-zone announcements (chat or action bar) also count as entering/leaving a safe zone.
     * Empty phrases mean "any message that mentions a safe zone and entering/leaving it".
     */
    public boolean serverZoneMessages = true;
    public String serverZoneEnterPhrase = "";
    public String serverZoneLeavePhrase = "";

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

    /** The minimap is round in both the Round shape and the SAO style. */
    public boolean roundMinimap() {
        return shape == Shape.ROUND || hudStyle == HudStyle.SAO;
    }

    public boolean sao() {
        return hudStyle == HudStyle.SAO;
    }

    /** Settings button: Square -> Round -> SAO -> Square. Picking SAO also turns the compass bar on. */
    public void cycleStyle() {
        if (hudStyle == HudStyle.SAO) {
            hudStyle = HudStyle.CLASSIC;
            shape = Shape.SQUARE;
        } else if (shape == Shape.SQUARE) {
            shape = Shape.ROUND;
        } else {
            hudStyle = HudStyle.SAO;
            compassBar = true;
        }
    }

    public String styleLabel() {
        return sao() ? "SAO" : shape.label;
    }

    /** Settings button: Heads -> Dots -> OFF -> Heads. */
    public void cyclePlayers() {
        if (!showPlayers) {
            showPlayers = true;
            playerIcons = PlayerIcons.HEADS;
        } else if (playerIcons == PlayerIcons.HEADS) {
            playerIcons = PlayerIcons.DOTS;
        } else {
            showPlayers = false;
        }
    }

    /** Adds an entity id to a list (used by the "mob I'm aiming at" button). */
    public static boolean addPattern(List<String> list, String blockId) {
        String p = cleanPattern(blockId);
        if (p == null || list.contains(p) || list.size() >= MAX_PATTERNS) return false;
        list.add(p);
        return true;
    }

    static String cleanPattern(String raw) {
        if (raw == null) return null;
        String p = raw.trim().toLowerCase(Locale.ROOT);
        if (p.isEmpty() || p.length() > 64 || !p.matches("[a-z0-9_.:/-]+")) return null;
        return p;
    }

    static List<String> cleanPatterns(List<String> raw, List<String> fallback) {
        if (raw == null) return new ArrayList<>(fallback);
        List<String> out = new ArrayList<>();
        for (String r : raw) {
            String p = cleanPattern(r);
            if (p != null && !out.contains(p) && out.size() < MAX_PATTERNS) out.add(p);
        }
        return out;
    }

    public int zoomBlocks() {
        return zoomBlocks;
    }

    /** Next zoom step (wraps around), as the Z key and the Settings button do. */
    public void cycleZoom() {
        zoomBlocks = ZOOM_BLOCKS[(indexOf(ZOOM_BLOCKS, zoomBlocks) + 1) % ZOOM_BLOCKS.length];
    }

    public static final boolean SAO_MOD = net.neoforged.fml.ModList.get().isLoaded("saomod");

    /** Whether the party panel shows (SAO has its own party list, so there it has its own switch). */
    public boolean partyPanelOn() {
        return SAO_MOD ? partyPanelWithSao : partyPanel;
    }

    public void togglePartyPanel() {
        if (SAO_MOD) partyPanelWithSao = !partyPanelWithSao;
        else partyPanel = !partyPanel;
    }

    /**
     * Once, with SAO loaded: a minimap on the right side moves down to 45% so SAO's quest tracker
     * (top-right, grows ~25 px per tracked quest) never runs into it. Later moves by the player are kept.
     */
    void applySaoLayout() {
        if (!SAO_MOD || saoLayoutDone) return;
        saoLayoutDone = true;
        if (posX < 0 || posY < 0) { // fresh install: top-right by default
            posX = 1;
            posY = 0.45;
        } else if (posX >= 0.5 && posY < 0.45) {
            posY = 0.45;
        }
    }

    public void cyclePartyAlert() {
        partyAlertPercent = PARTY_ALERT_CHOICES[(indexOf(PARTY_ALERT_CHOICES, partyAlertPercent) + 1) % PARTY_ALERT_CHOICES.length];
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
        instance.applySaoLayout();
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
        if (hudStyle == null) hudStyle = HudStyle.CLASSIC;
        if (playerIcons == null) playerIcons = PlayerIcons.HEADS;
        bossEntities = cleanPatterns(bossEntities, DEFAULT_BOSS_ENTITIES);
        if (npcFilter == null) npcFilter = NpcFilter.ALL;
        questNpcEntities = cleanPatterns(questNpcEntities, List.of());
        if (partyChatCommand == null) partyChatCommand = "";
        partyChatCommand = partyChatCommand.trim();
        if (partyChatCommand.startsWith("/")) partyChatCommand = partyChatCommand.substring(1);
        if (partyChatCommand.length() > 32) partyChatCommand = "";
        if (serverZoneEnterPhrase == null) serverZoneEnterPhrase = "";
        if (serverZoneLeavePhrase == null) serverZoneLeavePhrase = "";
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
        partyAlertPercent = Math.max(0, Math.min(90, partyAlertPercent));
        return this;
    }
}
