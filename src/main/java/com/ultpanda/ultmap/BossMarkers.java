package com.ultpanda.ultmap;

import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.hud.CompassBar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * SAO boss and labyrinth markers. The SAO mod builds boss doors from ordinary blocks and puts each
 * labyrinth in its own dimension, so instead of looking for special blocks UltMap:
 * <ul>
 *   <li>drops "Labyrinth" where you were standing on the floor when you went into a labyrinth dimension;</li>
 *   <li>drops "Boss Room" where you first see a floor boss the game has loaded near you, or where a boss bar
 *       appears while you are in a labyrinth.</li>
 * </ul>
 * Fair play: only what your game already has (your own position, mobs it loaded, boss bars it shows).
 */
public final class BossMarkers {
    private static final int SCAN_EVERY_TICKS = 10;
    private static final double BOSS_RANGE = 48;
    /** No second marker this close to an existing one of the same kind. */
    private static final int SPACING = 32;

    /** Spots marked this session, so a marker you deleted doesn't come straight back. */
    private static final Set<String> MARKED = new HashSet<>();
    private static int ticks;

    private BossMarkers() {}

    public static void reset() {
        ticks = 0;
    }

    /** SAO labyrinth dimensions have "labyrinth" in their id (e.g. "saomod:..._labyrinth_3"). */
    public static boolean isLabyrinth(String dimension) {
        return dimension != null && dimension.contains("labyrinth");
    }

    /** Called when the player changes dimension, with where they were standing just before. */
    static void dimensionChanged(String from, double x, double y, double z, String to) {
        if (!Settings.get().autoMarkBossRooms || from == null || from.isEmpty()) return;
        if (!isLabyrinth(to) || isLabyrinth(from)) return;
        if (mark(from, "Labyrinth", Waypoint.ICON_LABYRINTH, Palette.RGB[3], Mth.floor(x), Mth.floor(y), Mth.floor(z))) {
            MapState.showToast("Labyrinth", "Entrance marked on your map", 0xFFB65CFF);
        }
    }

    static void tick(ClientLevel level, LocalPlayer player) {
        Settings s = Settings.get();
        if (!s.autoMarkBossRooms || ++ticks < SCAN_EVERY_TICKS) return;
        ticks = 0;

        if (isLabyrinth(MapState.dimension) && CompassBar.bossBarsVisible()) {
            markBoss(player.getX(), player.getY(), player.getZ());
        }
        if (s.bossEntities.isEmpty()) return;
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BOSS_RANGE),
                e -> !(e instanceof Player) && e.isAlive());
        for (LivingEntity e : near) {
            if (s.bossEntities.contains(entityId(e))) markBoss(e.getX(), e.getY(), e.getZ());
        }
    }

    private static void markBoss(double x, double y, double z) {
        if (mark(MapState.dimension, "Boss Room", Waypoint.ICON_BOSS, Palette.RGB[4], Mth.floor(x), Mth.floor(y), Mth.floor(z))) {
            MapState.showToast("Boss Room Found", "Marked on your map", 0xFFFF5252);
        }
    }

    /** Adds the waypoint unless one of the same kind is already near. Returns true if it was added. */
    private static boolean mark(String dimension, String name, String icon, int color, int x, int y, int z) {
        String key = dimension + "|" + icon + "|" + Math.floorDiv(x, SPACING) + "|" + Math.floorDiv(z, SPACING);
        if (!MARKED.add(key)) return false;
        for (Waypoint w : MapState.WAYPOINTS.inDimension(dimension)) {
            if (icon.equals(w.icon) && Math.abs(w.x - x) <= SPACING && Math.abs(w.z - z) <= SPACING) return false;
        }
        Waypoint w = new Waypoint();
        w.name = name;
        w.icon = icon;
        w.color = color;
        w.dimension = dimension;
        w.x = x;
        w.y = y;
        w.z = z;
        MapState.WAYPOINTS.add(w);
        MapState.markersChanged();
        return true;
    }

    public static String entityId(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
    }

    /** Teach: the mob under the crosshair counts as a boss from now on. Returns a message for the player. */
    public static String teachBoss() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.hitResult instanceof EntityHitResult hit) || hit.getEntity() instanceof Player) {
            return "Aim at the boss first (close the menu, aim, press Y again).";
        }
        String id = entityId(hit.getEntity());
        Settings s = Settings.get();
        if (!Settings.addPattern(s.bossEntities, id)) return id + " is already a boss (or the list is full).";
        Settings.save();
        return "Now marking " + id + " as a boss.";
    }
}
