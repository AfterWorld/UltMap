package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.party.Party;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

/**
 * SAO-style compass strip across the top of the screen: headings, your visible waypoints and the
 * party members the game has loaded. It moves below boss bars when there are any.
 */
public final class CompassBar {
    private static final int MAX_W = 240, H = 12;
    private static final double SPAN = 180; // degrees shown edge to edge
    private static final int ACCENT = 0xFFA8E8FF;

    private static int bossBottom;
    private static long bossSeenAt;
    private static int bottom;

    private CompassBar() {}

    /** Lowest y the bar uses this frame (0 when hidden), so banners and toasts go below it. */
    public static int bottom() {
        return bottom;
    }

    /** True while the game is showing at least one boss bar. */
    public static boolean bossBarsVisible() {
        return System.currentTimeMillis() - bossSeenAt < 1000;
    }

    /** Boss bars are drawn one by one; remember where the last one ends. */
    public static void onBossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        long now = System.currentTimeMillis();
        int end = event.getY() + 6;
        if (now - bossSeenAt > 100) bossBottom = end;
        else bossBottom = Math.max(bossBottom, end);
        bossSeenAt = now;
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Settings s = Settings.get();
        if (player == null || mc.level == null || mc.gui.hud.isHidden() || !s.compassBar) {
            bottom = 0;
            return;
        }
        Font font = mc.font;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int w = Math.min(MAX_W, screenW - 40);
        int cx = screenW / 2, x = cx - w / 2;
        int y = System.currentTimeMillis() - bossSeenAt < 300 ? bossBottom + 3 : 3;
        double ppd = w / SPAN;

        float partial = delta.getGameTimeDeltaPartialTick(true);
        double heading = CompassMath.heading(player.getViewYRot(partial));
        double px = Mth.lerp(partial, player.xOld, player.getX());
        double pz = Mth.lerp(partial, player.zOld, player.getZ());

        // Background fades out toward both ends.
        int step = 4;
        for (int i = 0; i < w; i += step) {
            double t = Math.abs((i + step / 2.0) - w / 2.0) / (w / 2.0);
            int a = (int) (0x90 * (1 - t * t * t));
            g.fill(x + i, y, x + Math.min(w, i + step), y + H, a << 24 | 0x0A1018);
            int la = (int) (0xC0 * (1 - t * t));
            g.fill(x + i, y + H, x + Math.min(w, i + step), y + H + 1, la << 24 | (ACCENT & 0xFFFFFF));
        }

        // Ticks every 15 degrees, letters every 45.
        int first = (int) Math.ceil((heading - SPAN / 2) / 15.0) * 15;
        for (int deg = first; deg <= heading + SPAN / 2; deg += 15) {
            double rel = deg - heading;
            int tx = (int) Math.round(cx + rel * ppd);
            if (tx < x + 2 || tx > x + w - 2) continue;
            int fade = fadeAlpha(rel);
            String label = CompassMath.label(deg);
            if (label == null) {
                g.fill(tx, y + H - 4, tx + 1, y + H - 1, fade << 24 | 0xC8D0DC);
            } else {
                boolean north = label.equals("N");
                int color = (fade << 24) | (north ? 0xFF6B6B : label.length() == 1 ? 0xFFFFFF : 0xB8BEC8);
                g.text(font, label, tx - font.width(label) / 2 + 1, y + 2, color, label.length() == 1);
            }
        }

        // Center notch.
        g.fill(cx, y + H + 1, cx + 1, y + H + 4, ACCENT);
        g.fill(cx - 1, y + H + 1, cx + 2, y + H + 2, ACCENT);

        int markY = y + H + 6;
        String centerLabel = null;
        double bestRel = 6;
        if (s.showWaypoints) {
            for (Waypoint wp : MapState.WAYPOINTS.visibleIn(MapState.dimension)) {
                double rel = CompassMath.relative(CompassMath.bearing(wp.x + 0.5 - px, wp.z + 0.5 - pz), heading);
                if (Math.abs(rel) > SPAN / 2 - 4) continue;
                int mx = (int) Math.round(cx + rel * ppd);
                diamond(g, mx, markY, 0xFF000000 | wp.color);
                if (Math.abs(rel) < bestRel) {
                    bestRel = Math.abs(rel);
                    centerLabel = wp.name + "  " + Draw.distance(Math.hypot(wp.x + 0.5 - px, wp.z + 0.5 - pz));
                }
            }
        }
        if (s.showPlayers) {
            for (AbstractClientPlayer other : mc.level.players()) {
                if (other == player || other.isSpectator() || other.isInvisibleTo(player)) continue;
                String name = other.getGameProfile().name();
                int color = Party.colorOf(other);
                if (color == 0) color = com.ultpanda.ultmap.pk.Pk.color(other); // orange / red PK players too
                if (color == 0) continue;
                double ox = Mth.lerp(partial, other.xOld, other.getX()), oz = Mth.lerp(partial, other.zOld, other.getZ());
                double rel = CompassMath.relative(CompassMath.bearing(ox - px, oz - pz), heading);
                if (Math.abs(rel) > SPAN / 2 - 4) continue;
                Draw.dot(g, (int) Math.round(cx + rel * ppd), markY, 2, color);
                if (Math.abs(rel) < bestRel) {
                    bestRel = Math.abs(rel);
                    centerLabel = name + "  " + Draw.distance(Math.hypot(ox - px, oz - pz));
                }
            }
        }
        bottom = markY + 4;
        if (centerLabel != null) {
            int lw = font.width(centerLabel);
            int ly = markY + 5;
            g.fill(cx - lw / 2 - 3, ly - 1, cx + lw / 2 + 3, ly + Draw.LINE_H, 0x90000000);
            g.text(font, centerLabel, cx - lw / 2, ly, 0xFFFFFFFF, false);
            bottom = ly + Draw.LINE_H + 1;
        }
    }

    /** Things near the ends of the bar fade out. */
    private static int fadeAlpha(double rel) {
        double t = Math.abs(rel) / (SPAN / 2);
        return (int) Math.max(40, 255 * (1 - Math.pow(t, 4)));
    }

    private static void diamond(GuiGraphicsExtractor g, int cx, int cy, int color) {
        for (int r = -3; r <= 3; r++) {
            int half = 3 - Math.abs(r);
            g.fill(cx - half, cy + r, cx + half + 1, cy + r + 1, 0xFF000000);
        }
        for (int r = -2; r <= 2; r++) {
            int half = 2 - Math.abs(r);
            g.fill(cx - half, cy + r, cx + half + 1, cy + r + 1, color);
        }
    }
}
