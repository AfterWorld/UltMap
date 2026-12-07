package com.ultpanda.ultmap.npc;

import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.UltMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * NPCs the game has loaded around you, for the minimap and the big map.
 *
 * <p>An NPC is a player-shaped entity that is not a real player: vanilla mannequins and the SAO mod's town
 * NPCs are both {@link Avatar}s (the class players also extend), so they look like players but never appear in
 * the player list. A mob whose name carries an "NPC" tag ("\u00abNPC\u00bb", "[NPC]") counts too, for other servers.
 *
 * <p>Quest givers ("the green gem above their head") are recognised from what the game already has:
 * <ul>
 *   <li>an NPC kind you marked with "Mark quest NPC" (its entity id, like boss markers), or</li>
 *   <li>an item, display or marker armor stand floating right above the NPC's head, which is how many
 *       servers draw such markers.</li>
 * </ul>
 * Nothing here reads the SAO mod's own classes or packets; "Inspect" writes what the game knows about an NPC
 * to the log so the right rule can be picked from real data.
 */
public final class Npcs {
    /** Rescan every half second; NPCs barely move. */
    private static final int SCAN_EVERY_TICKS = 10;
    /** Horizontal reach of the scan; servers rarely send entities further than this. */
    private static final double RANGE = 160;
    private static final int MAX_NPCS = 200;
    public static final int COLOR = 0xFF68D8EE;       // SAO waypoint cyan
    public static final int QUEST_COLOR = 0xFF5EE05E; // the gem's green

    public record Npc(int entityId, String name, String typeId, double x, double y, double z, boolean quest) {}

    private static List<Npc> current = List.of();
    private static int ticks;

    private Npcs() {}

    public static void reset() {
        current = List.of();
        ticks = SCAN_EVERY_TICKS; // scan on the first tick in the new world
    }

    /** NPCs from the last scan, nearest first. Empty while NPCs are switched off. */
    public static List<Npc> all() {
        return current;
    }

    /** NPCs that pass the map filter (All / Quest only / OFF). */
    public static List<Npc> shown() {
        Settings.NpcFilter f = Settings.get().npcFilter;
        if (f == Settings.NpcFilter.OFF) return List.of();
        if (f == Settings.NpcFilter.ALL) return current;
        List<Npc> out = new ArrayList<>();
        for (Npc n : current) if (n.quest()) out.add(n);
        return out;
    }

    /** Where the NPC is this frame (it may have walked since the last scan); x and z. */
    public static double[] position(Npc npc, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(npc.entityId());
        if (e == null) return new double[]{npc.x(), npc.z()};
        return new double[]{net.minecraft.util.Mth.lerp(partial, e.xOld, e.getX()), net.minecraft.util.Mth.lerp(partial, e.zOld, e.getZ())};
    }

    public static void tick(ClientLevel level, LocalPlayer player) {
        if (Settings.get().npcFilter == Settings.NpcFilter.OFF) {
            current = List.of();
            return;
        }
        if (++ticks < SCAN_EVERY_TICKS) return;
        ticks = 0;
        // One pass over the loaded entities collects both NPCs and possible floating quest markers.
        AABB box = player.getBoundingBox().inflate(RANGE, 128, RANGE);
        List<Entity> found = new ArrayList<>();
        List<Entity> markers = new ArrayList<>();
        level.getEntities(player, box, e -> {
            if (!e.isAlive()) return false;
            if (isNpc(e)) {
                if (!e.isInvisibleTo(player)) found.add(e);
            } else if (isMarkerEntity(e)) {
                markers.add(e);
            }
            return false; // collected above; nothing to return
        });
        found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        int n = Math.min(found.size(), MAX_NPCS);
        List<Npc> out = new ArrayList<>(n);
        for (Entity e : found.subList(0, n)) {
            out.add(new Npc(e.getId(), nameOf(e), typeId(e), e.getX(), e.getY(), e.getZ(), isQuestGiver(e, markers)));
        }
        current = List.copyOf(out);
    }

    /** Player-shaped but not a player (mannequins, SAO town NPCs), or a mob whose name says it is an NPC. */
    public static boolean isNpc(Entity e) {
        if (e instanceof Player) return false;
        if (e instanceof Avatar) return true;
        Component custom = e.getCustomName();
        return custom != null && hasNpcTag(custom.getString());
    }

    static boolean hasNpcTag(String name) {
        String n = name.toUpperCase(Locale.ROOT);
        return n.contains("\u00abNPC\u00bb") || n.contains("[NPC]") || n.contains("(NPC)") || n.contains("<NPC>");
    }

    /** The NPC's name without an "NPC" tag, e.g. "Epicharmus". */
    public static String nameOf(Entity e) {
        Component custom = e.getCustomName();
        String raw = custom != null ? custom.getString() : e.getName().getString();
        return cleanName(raw);
    }

    static String cleanName(String raw) {
        String s = raw == null ? "" : raw.replaceAll("§.", "");
        s = s.replaceAll("(?i)\\s*(\u00abNPC\u00bb|\\[NPC]|\\(NPC\\)|<NPC>)\\s*", " ").trim().replaceAll("\\s+", " ");
        if (s.length() > 40) s = s.substring(0, 40);
        return s.isEmpty() ? "NPC" : s;
    }

    public static String typeId(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
    }

    /** A kind you marked as quest giver, or an item / display / marker stand floating above its head. */
    static boolean isQuestGiver(Entity npc, List<Entity> markers) {
        if (Settings.get().questNpcEntities.contains(typeId(npc))) return true;
        for (Entity p : npc.getPassengers()) if (isMarkerEntity(p)) return true;
        if (markers.isEmpty()) return false;
        AABB head = aboveHead(npc);
        for (Entity m : markers) if (head.contains(m.position())) return true;
        return false;
    }

    private static boolean isQuestGiver(ClientLevel level, Entity npc) {
        return isQuestGiver(npc, level.getEntities(npc, aboveHead(npc), Npcs::isMarkerEntity));
    }

    /** A small box from just above the head to about a block and a half higher. */
    private static AABB aboveHead(Entity npc) {
        double top = npc.getY() + npc.getBbHeight();
        return new AABB(npc.getX() - 0.6, top + 0.05, npc.getZ() - 0.6, npc.getX() + 0.6, top + 1.6, npc.getZ() + 0.6);
    }

    private static boolean isMarkerEntity(Entity e) {
        return e instanceof Display || e instanceof ItemEntity || e instanceof ArmorStand stand && stand.isMarker();
    }

    // ------------------------------------------------------------------ aiming tools

    private static Entity aimed() {
        Minecraft mc = Minecraft.getInstance();
        return mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
    }

    /** "Mark quest NPC": the kind of NPC under the crosshair counts as a quest giver (press again to undo). */
    public static String toggleQuestKind() {
        Entity e = aimed();
        if (e == null || !isNpc(e)) return "Aim at an NPC first (close the menu, aim, open it again).";
        String id = typeId(e);
        Settings s = Settings.get();
        if (s.questNpcEntities.remove(id)) {
            Settings.save();
            ticks = SCAN_EVERY_TICKS;
            return id + " no longer counts as a quest giver.";
        }
        if (!Settings.addPattern(s.questNpcEntities, id)) return "Could not add " + id + " (the list is full).";
        Settings.save();
        ticks = SCAN_EVERY_TICKS;
        return "Every " + id + " now shows as a quest giver. Press again to undo.";
    }

    /**
     * "Inspect": writes everything the game knows about the entity under the crosshair to logs/latest.log
     * (search for "UltMap inspect"), so it can be compared between an NPC with the green gem and one without.
     */
    public static String inspect() {
        Minecraft mc = Minecraft.getInstance();
        Entity e = aimed();
        if (e == null || mc.level == null) return "Aim at an NPC first (close the menu, aim, open it again).";
        List<String> lines = new ArrayList<>();
        lines.add("type=" + typeId(e) + " npc=" + isNpc(e) + " questGiver=" + isQuestGiver(mc.level, e)
                + " classes=" + classChain(e.getClass()));
        lines.add("name=\"" + e.getName().getString() + "\" custom=" + quoted(e.getCustomName())
                + " customVisible=" + e.isCustomNameVisible() + " display=\"" + e.getDisplayName().getString() + "\"");
        lines.add("pos=" + fmt(e.getX()) + " " + fmt(e.getY()) + " " + fmt(e.getZ()) + " height=" + fmt(e.getBbHeight())
                + " glowing=" + e.isCurrentlyGlowing() + " team=" + (e.getTeam() == null ? "-" : e.getTeam().getName()));
        List<SynchedEntityData.DataValue<?>> data = e.getEntityData().getNonDefaultValues();
        if (data != null) {
            for (SynchedEntityData.DataValue<?> v : data) lines.add("data[" + v.id() + "]=" + shorten(String.valueOf(v.value())));
        }
        for (Entity p : e.getPassengers()) lines.add("passenger " + describe(e, p));
        if (e.getVehicle() != null) lines.add("vehicle " + describe(e, e.getVehicle()));
        AABB near = e.getBoundingBox().inflate(1.5, 3, 1.5);
        for (Entity n : mc.level.getEntities(e, near, x -> !(x instanceof Player))) lines.add("nearby " + describe(e, n));

        UltMap.LOGGER.info("[UltMap inspect] ---- {} ----", nameOf(e));
        for (String line : lines) UltMap.LOGGER.info("[UltMap inspect] {}", line);
        return "Inspected " + nameOf(e) + " (" + typeId(e) + ", " + (data == null ? 0 : data.size())
                + " data values). Details are in logs/latest.log under \"UltMap inspect\".";
    }

    private static String describe(Entity from, Entity e) {
        String extra = e instanceof ItemEntity item ? " item=" + item.getItem()
                : e instanceof Display ? " display" : e instanceof ArmorStand s ? " marker=" + s.isMarker() : "";
        return typeId(e) + extra + " name=" + quoted(e.getCustomName())
                + " dy=" + fmt(e.getY() - from.getY()) + " dist=" + fmt(Math.hypot(e.getX() - from.getX(), e.getZ() - from.getZ()));
    }

    private static String classChain(Class<?> c) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; c != null && c != Object.class && i < 8; c = c.getSuperclass(), i++) {
            if (!sb.isEmpty()) sb.append(" < ");
            sb.append(c.getSimpleName());
        }
        return sb.toString();
    }

    private static String quoted(Component c) {
        return c == null ? "-" : "\"" + c.getString() + "\"";
    }

    private static String shorten(String s) {
        return s.length() > 160 ? s.substring(0, 160) + "..." : s;
    }

    private static String fmt(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }
}
