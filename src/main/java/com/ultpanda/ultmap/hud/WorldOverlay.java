package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Draws waypoint labels and safe-zone borders "in the world" by projecting them onto the HUD.
 * They show through walls, like waypoints in other minimaps.
 */
public final class WorldOverlay {
    private static final double BORDER_RANGE = 48;
    private static final int MAX_BORDER_SEGMENTS = 3000;
    private static final double NAME_RADIUS = 70; // show names for labels near the crosshair

    private static double trackedFov = -1;

    private WorldOverlay() {}

    /**
     * Remember the real field of view each frame (it changes when sprinting, flying, zooming).
     * In NeoForge 26.2 this event only fires for the world view, not the held-item view.
     */
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        trackedFov = event.getFOV();
    }

    private static double fov(Minecraft mc) {
        if (trackedFov > 0) return trackedFov;
        Object configured = mc.options.fov().get();
        return configured instanceof Number n ? n.doubleValue() : 70.0;
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.hud.isHidden()) return;
        Settings s = Settings.get();
        if (!s.waypointLabelsInWorld && !s.zoneBordersInWorld) return;

        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 cam = camera.position();
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        Projector projector = new Projector(cam.x, cam.y, cam.z, camera.yRot(), camera.xRot(), fov(mc), w, h);

        if (s.zoneBordersInWorld) drawZoneBorders(g, projector, player);
        if (s.waypointLabelsInWorld) drawWaypointLabels(g, mc.font, projector, cam, w, h);
    }

    private static void drawWaypointLabels(GuiGraphicsExtractor g, Font font, Projector projector, Vec3 cam, int w, int h) {
        double[] screen = new double[2];
        for (Waypoint wp : MapState.WAYPOINTS.visibleIn(MapState.dimension)) {
            double dist = wp.distanceTo(cam.x, cam.y, cam.z);
            if (dist < 3) continue;
            if (!projector.project(wp.x + 0.5, wp.y + 1.0, wp.z + 0.5, screen)) continue;
            int sx = (int) screen[0], sy = (int) screen[1];
            if (sx < -20 || sy < -20 || sx > w + 20 || sy > h + 20) continue;

            Draw.waypointIcon(g, font, wp, sx, sy);
            String label = Draw.distance(dist);
            double fromCenter = Math.hypot(sx - w / 2.0, sy - h / 2.0);
            if (fromCenter < NAME_RADIUS) label = wp.name + "  " + label;
            int lw = font.width(label);
            g.fill(sx - lw / 2 - 2, sy + 8, sx + lw / 2 + 3, sy + 9 + Draw.LINE_H, 0x90000000);
            g.text(font, label, sx - lw / 2 + 1, sy + 9, 0xFFFFFFFF, false);
        }
    }

    private static void drawZoneBorders(GuiGraphicsExtractor g, Projector projector, LocalPlayer player) {
        double px = player.getX(), pz = player.getZ();
        int fallbackY = Mth.floor(player.getY());
        int budget = MAX_BORDER_SEGMENTS;
        double[] a = new double[3], b = new double[3], sa = new double[2], sb = new double[2];

        for (SafeZone zone : MapState.ZONES.inDimension(MapState.dimension)) {
            if (px < zone.minX() - BORDER_RANGE || px > zone.maxX() + BORDER_RANGE
                    || pz < zone.minZ() - BORDER_RANGE || pz > zone.maxZ() + BORDER_RANGE) continue;
            int color = 0xD0000000 | zone.color;
            int n = zone.points.size();
            for (int i = 0; i < n && budget > 0; i++) {
                SafeZone.Point p1 = zone.points.get(i), p2 = zone.points.get((i + 1) % n);
                double ex = p2.x - p1.x, ez = p2.z - p1.z;
                int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(ex), Math.abs(ez))));
                double prevX = 0, prevY = 0, prevZ = 0;
                boolean hasPrev = false;
                for (int k = 0; k <= steps && budget > 0; k++) {
                    double x = p1.x + 0.5 + ex * k / steps, z = p1.z + 0.5 + ez * k / steps;
                    if (Math.hypot(x - px, z - pz) > BORDER_RANGE) {
                        hasPrev = false;
                        continue;
                    }
                    double y = groundY(player, Mth.floor(x), Mth.floor(z), fallbackY) + 0.05;
                    if (hasPrev) {
                        projector.toCamera(prevX, prevY, prevZ, a);
                        projector.toCamera(x, y, z, b);
                        if (Projector.clipNear(a, b) && projector.toScreen(a, sa) && projector.toScreen(b, sb)) {
                            Draw.line(g, (float) sa[0], (float) sa[1], (float) sb[0], (float) sb[1], 2, color);
                            budget--;
                        }
                    }
                    prevX = x;
                    prevY = y;
                    prevZ = z;
                    hasPrev = true;
                }
                // A short post at each corner makes the shape easy to read.
                if (Math.hypot(p1.x + 0.5 - px, p1.z + 0.5 - pz) <= BORDER_RANGE) {
                    double y = groundY(player, p1.x, p1.z, fallbackY);
                    projector.toCamera(p1.x + 0.5, y, p1.z + 0.5, a);
                    projector.toCamera(p1.x + 0.5, y + 1.5, p1.z + 0.5, b);
                    if (Projector.clipNear(a, b) && projector.toScreen(a, sa) && projector.toScreen(b, sb)) {
                        Draw.line(g, (float) sa[0], (float) sa[1], (float) sb[0], (float) sb[1], 2, color);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ ground height for borders

    /** Ground heights by column, refreshed every second so the border follows block changes but stays cheap. */
    private static final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap GROUND = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
    private static long groundClearedAt;
    /** How far above you the border looks for ground, so a roof or SAO's invisible ceiling is never "the ground". */
    private static final int ABOVE_PLAYER = 16, MAX_DESCENT = 48;

    /**
     * Where a border should sit at this column: the walkable ground, not the top of a tree. The map's own height
     * is the highest block (leaves, logs), which made borders spike up every tree they crossed. This uses the
     * loaded world: start at the highest non-leaf block (but no more than 16 above you, which skips roofs and
     * ceilings), then step down through logs, leaves, plants, snow and anything else you can walk through.
     * Chunks that aren't loaded fall back to the map, then to your own height.
     */
    static int groundY(LocalPlayer player, int x, int z, int fallbackY) {
        long now = System.currentTimeMillis();
        if (now - groundClearedAt > 1000 || GROUND.size() > 20_000) {
            GROUND.clear();
            groundClearedAt = now;
        }
        long key = BlockPos.asLong(x, 0, z);
        if (GROUND.containsKey(key)) return GROUND.get(key);
        int y = findGround((ClientLevel) player.level(), x, z, fallbackY);
        GROUND.put(key, y);
        return y;
    }

    private static int findGround(ClientLevel level, int x, int z, int fallbackY) {
        if (!level.hasChunk(x >> 4, z >> 4) || MapState.caveMode) {
            int ground = MapState.CACHE.surfaceY(x, z);
            return ground == Integer.MIN_VALUE ? fallbackY : ground;
        }
        int y = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), fallbackY + ABOVE_PLAYER);
        int bottom = Math.max(level.getMinY(), y - MAX_DESCENT);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        while (y > bottom) {
            BlockState below = level.getBlockState(pos.set(x, y - 1, z));
            if (isGround(below)) return y;
            y--;
        }
        return fallbackY;
    }

    /** Solid ground you could stand on: not a trunk, leaves, plants, snow layers or air. */
    private static boolean isGround(BlockState state) {
        if (state.isAir() || state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) return false;
        return state.blocksMotion() || !state.getFluidState().isEmpty();
    }
}
