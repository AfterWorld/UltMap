package com.ultpanda.ultmap.npc;

import com.ultpanda.ultmap.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * NPCs the game has loaded around you, for the minimap and the big map.
 *
 * <p>An NPC is a player-shaped entity that is not a real player: vanilla mannequins and the SAO mod's town
 * NPCs are both {@link Avatar}s (the class players also extend), so they look like players but never appear in
 * the player list. A mob whose name carries an "NPC" tag ("«NPC»", "[NPC]") counts too, for other servers.
 * Nothing here reads the SAO mod's own classes or packets.
 */
public final class Npcs {
    /** Rescan every half second; NPCs barely move. */
    private static final int SCAN_EVERY_TICKS = 10;
    /** Horizontal reach of the scan; servers rarely send entities further than this. */
    private static final double RANGE = 160;
    private static final int MAX_NPCS = 200;
    public static final int COLOR = 0xFF68D8EE; // SAO waypoint cyan

    public record Npc(int entityId, String name, double x, double z) {}

    private static List<Npc> current = List.of();
    private static int ticks;

    private Npcs() {}

    public static void reset() {
        current = List.of();
        ticks = SCAN_EVERY_TICKS; // scan on the first tick in the new world
    }

    /** NPCs from the last scan, nearest first. Empty while NPCs are switched off. */
    public static List<Npc> shown() {
        return current;
    }

    /** Where the NPC is this frame (it may have walked since the last scan); x and z. */
    public static double[] position(Npc npc, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(npc.entityId());
        if (e == null) return new double[]{npc.x(), npc.z()};
        return new double[]{Mth.lerp(partial, e.xOld, e.getX()), Mth.lerp(partial, e.zOld, e.getZ())};
    }

    public static void tick(ClientLevel level, LocalPlayer player) {
        if (!Settings.get().showNpcs) {
            current = List.of();
            return;
        }
        if (++ticks < SCAN_EVERY_TICKS) return;
        ticks = 0;
        AABB box = player.getBoundingBox().inflate(RANGE, 128, RANGE);
        List<Entity> found = level.getEntities(player, box, e -> e.isAlive() && isNpc(e) && !e.isInvisibleTo(player));
        found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        int n = Math.min(found.size(), MAX_NPCS);
        List<Npc> out = new ArrayList<>(n);
        for (Entity e : found.subList(0, n)) out.add(new Npc(e.getId(), nameOf(e), e.getX(), e.getZ()));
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
        return n.contains("«NPC»") || n.contains("[NPC]") || n.contains("(NPC)") || n.contains("<NPC>");
    }

    /** The NPC's name without an "NPC" tag, e.g. "Epicharmus". */
    public static String nameOf(Entity e) {
        Component custom = e.getCustomName();
        return cleanName(custom != null ? custom.getString() : e.getName().getString());
    }

    static String cleanName(String raw) {
        String s = raw == null ? "" : raw.replaceAll("§.", "");
        s = s.replaceAll("(?i)\\s*(«NPC»|\\[NPC]|\\(NPC\\)|<NPC>)\\s*", " ").trim().replaceAll("\\s+", " ");
        if (s.length() > 40) s = s.substring(0, 40);
        return s.isEmpty() ? "NPC" : s;
    }
}
