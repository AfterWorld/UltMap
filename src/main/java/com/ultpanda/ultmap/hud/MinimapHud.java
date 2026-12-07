package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.map.SmoothPainter;
import com.ultpanda.ultmap.party.Party;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws the minimap with players, waypoints, zone arrows, compass, info lines and the zone banner.
 * The map image is repainted at the screen's real resolution up to 30 times a second.
 */
public final class MinimapHud {
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_DIM = 0xFFB8BEC8;
    private static final int LINE_H = Draw.LINE_H;
    private static final int MAX_ZONE_ARROWS = 4;
    private static final double ZONE_ARROW_RANGE = 2000;
    private static final long MIN_REPAINT_MS = 33;
    private static final int MAX_RES = 400;

    private static final SmoothPainter PAINTER = new SmoothPainter();
    private static long lastPaint;
    /** Wait at least this long between repaints; grows on slow PCs so the frame rate is protected. */
    private static long repaintGap = MIN_REPAINT_MS;
    private static double paintedX, paintedZ;
    private static int paintedRes, paintedShown, paintedVersion = -1;
    private static Settings.Shape paintedShape;

    private MinimapHud() {}

    /** Where the minimap is this frame, and how world positions map onto it. */
    private record View(int x, int y, int size, double px, double pz, double scale, boolean round) {
        int cx() { return x + size / 2; }
        int cy() { return y + size / 2; }
        double sx(double wx) { return x + size / 2.0 + (wx - px) * scale; }
        double sy(double wz) { return y + size / 2.0 + (wz - pz) * scale; }

        boolean inside(double sx, double sy, double pad) {
            double dx = sx - (x + size / 2.0), dy = sy - (y + size / 2.0), half = size / 2.0 - pad;
            return round ? dx * dx + dy * dy <= half * half : Math.abs(dx) <= half && Math.abs(dy) <= half;
        }

        /** Pulls an off-map point back onto the map's edge, along the line from the center. */
        double[] clampToEdge(double sx, double sy, double pad) {
            double cxd = x + size / 2.0, cyd = y + size / 2.0;
            double dx = sx - cxd, dy = sy - cyd, half = size / 2.0 - pad;
            double m = round ? Math.hypot(dx, dy) : Math.max(Math.abs(dx), Math.abs(dy));
            if (m <= half || m == 0) return new double[]{sx, sy};
            double k = half / m;
            return new double[]{cxd + dx * k, cyd + dy * k};
        }
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.hud.isHidden()) return;

        drawBanner(g, mc);
        Toasts.render(g, mc);

        Settings s = Settings.get();
        if (!s.enabled) return;

        Font font = mc.font;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        MinimapLayout layout = MinimapLayout.compute(screenW, screenH, s);
        int x = layout.x(), y = layout.y(), size = layout.size();

        float partial = delta.getGameTimeDeltaPartialTick(true);
        double px = Mth.lerp(partial, player.xOld, player.getX());
        double pz = Mth.lerp(partial, player.zOld, player.getZ());
        int shown = s.zoomBlocks();
        int res = Math.max(64, Math.min(MAX_RES, (int) Math.round(size * mc.getWindow().getGuiScale() * s.quality.scale)));
        Settings.Shape shape = s.roundMinimap() ? Settings.Shape.ROUND : Settings.Shape.SQUARE;
        repaintIfNeeded(px, pz, res, shown, shape);
        if (!MapState.MINIMAP_TEXTURE.ready()) return;

        // Markers are placed relative to where the image was painted, so they never drift from the terrain.
        boolean round = shape == Settings.Shape.ROUND;
        View view = new View(x, y, size, paintedX, paintedZ, size / (double) shown, round);

        g.blit(RenderPipelines.GUI_TEXTURED, MapState.MINIMAP_TEXTURE.id, x, y, 0f, 0f,
                size, size, paintedRes, paintedRes, paintedRes, paintedRes, 0xFFFFFFFF);
        if (s.sao()) SaoRing.draw(g, x, y, size, ringColor());

        if (s.zoneArrows) drawZoneArrows(g, font, view, shown);
        if (s.showWaypoints) drawWaypoints(g, font, view);
        drawNpcs(g, view, partial);
        if (s.showPlayers) drawPlayers(g, font, view, player, partial, s.showPlayerNames, s.showPlayerDistance,
                s.playerIcons == Settings.PlayerIcons.DOTS);

        float arrowScale = Math.max(0.8f, size / 100f);
        Draw.playerArrow(g, (float) view.sx(px), (float) view.sy(pz), player.getViewYRot(partial), arrowScale);

        // Compass letters sit on the edge; north is always up.
        int cx = view.cx(), cy = view.cy();
        if (s.sao()) {
            g.text(font, "N", cx - font.width("N") / 2 + 1, y - 4, 0xFFFF6B6B, true);
        } else {
            compassLetter(g, font, "N", cx, y - 4, 0xFFFF5555);
            compassLetter(g, font, "S", cx, y + size - 4, TEXT);
            compassLetter(g, font, "W", x, cy - 4, TEXT);
            compassLetter(g, font, "E", x + size, cy - 4, TEXT);
        }

        int ty = y + size + 5;
        BlockPos pos = player.blockPosition();
        if (s.showCoords) {
            centered(g, font, pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), cx, ty, TEXT);
            ty += LINE_H + 1;
        }
        if (s.showBiome) {
            Component biome = mc.level.getBiome(pos).unwrapKey()
                    .map(k -> (Component) Component.translatable("biome." + k.identifier().getNamespace() + "." + k.identifier().getPath()))
                    .orElse(Component.literal("Unknown"));
            g.text(font, biome, cx - font.width(biome) / 2, ty, TEXT_DIM, true);
            ty += LINE_H + 1;
        }
        if (s.showZoneStatus && MapState.currentZone != null) {
            centered(g, font, "Safe zone: " + MapState.currentZone.name, cx, ty, 0xFF000000 | MapState.currentZone.color);
        } else if (s.showZoneStatus && MapState.serverSafeZone) {
            centered(g, font, "Safe zone", cx, ty, 0xFF8FE08F);
        }
    }

    /** Light cyan normally; the safe zone's color (softened) while you are in one. */
    private static int ringColor() {
        if (MapState.currentZone != null) return 0xF0000000 | com.ultpanda.ultmap.map.Shading.mix(MapState.currentZone.color, 0xFFFFFF, 0.35);
        if (MapState.serverSafeZone) return 0xF0B4F0B4;
        return 0xF0A8E8FF;
    }

    private static void repaintIfNeeded(double px, double pz, int res, int shown, Settings.Shape shape) {
        long now = System.currentTimeMillis();
        boolean layoutChanged = res != paintedRes || shown != paintedShown || shape != paintedShape
                || paintedVersion != MapState.version || !MapState.MINIMAP_TEXTURE.ready();
        double moved = Math.abs(px - paintedX) + Math.abs(pz - paintedZ);
        boolean contentChanged = MapState.minimapDirty || moved > shown / (double) res * 0.5;
        if (!layoutChanged && (!contentChanged || now - lastPaint < repaintGap)) return;
        long started = System.nanoTime();

        MapState.MINIMAP_TEXTURE.ensureSize(res, res);
        double bpt = shown / (double) res;
        PAINTER.paint(MapState.MINIMAP_TEXTURE, MapState.CACHE, MapState.ZONES.inDimension(MapState.dimension),
                px - shown / 2.0, pz - shown / 2.0, bpt,
                shape == Settings.Shape.ROUND ? SmoothPainter.Mask.ROUND : SmoothPainter.Mask.SQUARE, true);
        paintedX = px;
        paintedZ = pz;
        paintedRes = res;
        paintedShown = shown;
        paintedShape = shape;
        paintedVersion = MapState.version;
        MapState.minimapDirty = false;
        lastPaint = now;
        // Spend at most about an eighth of the time painting.
        long costMs = (System.nanoTime() - started) / 1_000_000;
        repaintGap = Math.max(MIN_REPAINT_MS, costMs * 8);
    }

    // ------------------------------------------------------------------ markers

    private record PlayerMark(AbstractClientPlayer player, double sx, double sy, double dist, boolean edge) {}

    /**
     * Heads of every player the game has loaded around you. Players beyond the map's edge are pinned to the
     * edge in their direction (with a lighter border), so you see them as soon as the game sends them instead
     * of only once they are inside the zoomed-in view. Overlapping heads become one; labels can show distance.
     */
    private static void drawPlayers(GuiGraphicsExtractor g, Font font, View view, LocalPlayer self, float partial,
                                    boolean names, boolean distance, boolean dots) {
        int headSize = dots ? 7 : Math.max(6, view.size() / 12);
        int edgeHead = Math.max(5, headSize * 3 / 4);
        double selfX = Mth.lerp(partial, self.xOld, self.getX()), selfZ = Mth.lerp(partial, self.zOld, self.getZ());
        List<PlayerMark> marks = new ArrayList<>();
        for (AbstractClientPlayer other : Minecraft.getInstance().level.players()) {
            if (other == self || other.isSpectator() || other.isInvisibleTo(self)) continue;
            double ox = Mth.lerp(partial, other.xOld, other.getX());
            double oz = Mth.lerp(partial, other.zOld, other.getZ());
            double sx = view.sx(ox), sy = view.sy(oz);
            double pad = headSize / 2.0 + 3;
            boolean edge = !view.inside(sx, sy, pad);
            if (edge) {
                double[] p = view.clampToEdge(sx, sy, edgeHead / 2.0 + 3);
                sx = p[0];
                sy = p[1];
            }
            marks.add(new PlayerMark(other, sx, sy, Math.hypot(ox - selfX, oz - selfZ), edge));
        }
        if (marks.isEmpty()) return;
        marks.sort(Comparator.comparingDouble(PlayerMark::dist));
        List<Clusters.Group<PlayerMark>> groups = Clusters.group(marks, PlayerMark::sx, PlayerMark::sy, headSize * 1.6);

        for (int i = groups.size() - 1; i >= 0; i--) { // nearest drawn last, on top
            Clusters.Group<PlayerMark> group = groups.get(i);
            PlayerMark m = group.first();
            List<AbstractClientPlayer> players = new ArrayList<>();
            for (PlayerMark member : group.members()) players.add(member.player());
            int party = Party.groupColor(players); // 0 = nobody in the group is in your party
            int gx = (int) group.x(), gy = (int) group.y();
            if (dots) {
                Draw.dot(g, gx, gy, m.edge() ? 2 : 3, party != 0 ? party : 0xFFFFFFFF);
            } else if (m.edge()) {
                Draw.head(g, m.player(), gx, gy, edgeHead, party != 0 ? party : 0xFFD8DEE8);
            } else {
                Draw.head(g, m.player(), gx, gy, headSize, party != 0 ? party : 0xFF000000);
            }
        }
        if (names) {
            int[] bounds = {view.x() + 1, view.y() + 1, view.x() + view.size() - 1, view.y() + view.size() - 1};
            NameLabels.draw(g, font, groups, m -> label(m.player(), m.dist(), distance), headSize, bounds,
                    m -> labelColor(m.player()),
                    new int[]{view.cx() - 7, view.cy() - 7, view.cx() + 8, view.cy() + 8}); // never over your own arrow
        }
    }

    /** Name label color: the party / health color, or white for everyone else. */
    public static int labelColor(AbstractClientPlayer player) {
        int c = Party.colorOf(player);
        return c != 0 ? c : 0xFFFFFFFF;
    }

    /** "Steve" or "Steve 42m". */
    public static String label(AbstractClientPlayer player, double dist, boolean distance) {
        String name = player.getGameProfile().name();
        return distance ? name + " " + Draw.distance(dist) : name;
    }

    /** NPCs inside the map (no edge pinning: they are only useful nearby). Quest givers are drawn on top. */
    private static void drawNpcs(GuiGraphicsExtractor g, View view, float partial) {
        List<com.ultpanda.ultmap.npc.Npcs.Npc> npcs = com.ultpanda.ultmap.npc.Npcs.shown();
        for (int pass = 0; pass < 2; pass++) {
            for (com.ultpanda.ultmap.npc.Npcs.Npc n : npcs) {
                if (n.quest() != (pass == 1)) continue;
                double[] p = com.ultpanda.ultmap.npc.Npcs.position(n, partial);
                double sx = view.sx(p[0]), sy = view.sy(p[1]);
                if (view.inside(sx, sy, 5)) Draw.npc(g, (int) sx, (int) sy, n.quest());
            }
        }
    }

    private static void drawWaypoints(GuiGraphicsExtractor g, Font font, View view) {
        for (Waypoint w : MapState.WAYPOINTS.visibleIn(MapState.dimension)) {
            double[] p = view.clampToEdge(view.sx(w.x + 0.5), view.sy(w.z + 0.5), 8);
            Draw.waypointIcon(g, font, w, (int) p[0], (int) p[1]);
        }
    }

    /** Arrows on the minimap's edge pointing at safe zones that are off the map, with their distance. */
    private static void drawZoneArrows(GuiGraphicsExtractor g, Font font, View view, int shownBlocks) {
        double half = shownBlocks / 2.0;
        record Target(SafeZone zone, double x, double z, double dist) {}
        List<Target> targets = new ArrayList<>();
        for (SafeZone zone : MapState.ZONES.inDimension(MapState.dimension)) {
            if (zone == MapState.currentZone) continue;
            double[] near = zone.nearestPoint(view.px() - 0.5, view.pz() - 0.5);
            double nx = near[0] + 0.5, nz = near[1] + 0.5;
            if (view.inside(view.sx(nx), view.sy(nz), 4)) continue; // its edge is already on the map
            double dist = Math.hypot(nx - view.px(), nz - view.pz());
            if (dist > half * 0.5 && dist <= ZONE_ARROW_RANGE) targets.add(new Target(zone, nx, nz, dist));
        }
        targets.sort(Comparator.comparingDouble(Target::dist));

        for (int i = 0; i < targets.size() && i < MAX_ZONE_ARROWS; i++) {
            Target t = targets.get(i);
            double dx = t.x() - view.px(), dz = t.z() - view.pz();
            double[] edge = view.clampToEdge(view.sx(t.x()), view.sy(t.z()), 8);
            float angle = (float) Math.atan2(dx, -dz); // 0 = up (north), clockwise
            int color = 0xFF000000 | t.zone().color;
            Draw.arrow(g, (float) edge[0], (float) edge[1], angle, 0.8f, color, false);

            String label = Draw.distance(t.dist());
            int lw = font.width(label);
            double len = Math.max(1, Math.hypot(edge[0] - view.cx(), edge[1] - view.cy()));
            double lx = edge[0] - (edge[0] - view.cx()) / len * 12;
            double ly = edge[1] - (edge[1] - view.cy()) / len * 12;
            int tx = (int) lx - lw / 2, tyy = (int) ly - 4;
            g.fill(tx - 1, tyy - 1, tx + lw + 1, tyy + LINE_H, 0x90000000);
            g.text(font, label, tx, tyy, color, false);
        }
    }

    // ------------------------------------------------------------------ text

    private static void compassLetter(GuiGraphicsExtractor g, Font font, String letter, int cx, int y, int color) {
        int w = font.width(letter);
        g.fill(cx - w / 2 - 2, y - 1, cx + w / 2 + 3, y + LINE_H, 0xD00E1014);
        g.text(font, letter, cx - w / 2 + 1, y, color, false);
    }

    private static void centered(GuiGraphicsExtractor g, Font font, String text, int cx, int y, int color) {
        g.text(font, text, cx - font.width(text) / 2, y, color, true);
    }

    private static void drawBanner(GuiGraphicsExtractor g, Minecraft mc) {
        if (MapState.bannerText == null) return;
        long left = MapState.bannerUntil - System.currentTimeMillis();
        if (left <= 0) {
            MapState.bannerText = null;
            return;
        }
        Font font = mc.font;
        int alpha = (int) (255 * Math.min(1.0, left / 500.0));
        if (alpha < 8) return;
        int screenW = mc.getWindow().getGuiScaledWidth();
        String text = MapState.bannerText;
        int w = font.width(text);
        int x = screenW / 2 - w / 2;
        int y = Math.max(32, CompassBar.bottom() + 6);
        g.fill(x - 6, y - 4, x + w + 6, y + LINE_H + 3, (alpha * 3 / 4) << 24);
        g.text(font, text, x, y, (alpha << 24) | (MapState.bannerColor & 0xFFFFFF), true);
    }
}
