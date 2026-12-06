package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.MapState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** SAO-style toast: a big title between two thin glowing lines, a smaller colored line under it. */
public final class Toasts {
    private Toasts() {}

    public static void render(GuiGraphicsExtractor g, Minecraft mc) {
        if (MapState.toastTitle == null) return;
        long now = System.currentTimeMillis();
        if (now >= MapState.toastUntil) {
            MapState.toastTitle = null;
            return;
        }
        double in = Math.min(1, (now - MapState.toastStart) / 200.0);
        double out = Math.min(1, (MapState.toastUntil - now) / 600.0);
        int alpha = (int) (255 * Math.min(in, out));
        if (alpha < 8) return;

        Font font = mc.font;
        int screenW = mc.getWindow().getGuiScaledWidth(), screenH = mc.getWindow().getGuiScaledHeight();
        int cx = screenW / 2;
        int y = Math.max(CompassBar.bottom() + 12, screenH / 5);
        float scale = 1.5f;
        String title = MapState.toastTitle;
        int tw = (int) (font.width(title) * scale);

        // Title, slightly enlarged.
        g.pose().pushMatrix();
        g.pose().translate(cx - tw / 2f, y);
        g.pose().scale(scale, scale);
        g.text(font, title, 0, 0, (alpha << 24) | 0xFFFFFF, true);
        g.pose().popMatrix();

        int color = MapState.toastColor & 0xFFFFFF;
        int lineY = y + (int) (Draw.LINE_H * scale / 2) - 1;
        fadeLine(g, cx - tw / 2 - 8, lineY, -70, color, alpha);
        fadeLine(g, cx + tw / 2 + 8, lineY, 70, color, alpha);

        String sub = MapState.toastSubtitle;
        if (sub != null && !sub.isEmpty()) {
            int sy = y + (int) (Draw.LINE_H * scale) + 4;
            int sw = font.width(sub);
            g.fill(cx - sw / 2 - 6, sy - 2, cx + sw / 2 + 6, sy + Draw.LINE_H + 1, (alpha / 2) << 24);
            g.text(font, sub, cx - sw / 2, sy, (alpha << 24) | color, false);
        }
    }

    /** A 1-pixel line from (x, y) going {@code length} pixels (negative = left), fading toward its far end. */
    private static void fadeLine(GuiGraphicsExtractor g, int x, int y, int length, int rgb, int alpha) {
        int n = Math.abs(length), dir = Integer.signum(length);
        for (int i = 0; i < n; i += 2) {
            int a = (int) (alpha * (1 - i / (double) n));
            int x1 = x + dir * i, x2 = x + dir * (i + 2);
            g.fill(Math.min(x1, x2), y, Math.max(x1, x2), y + 1, (a << 24) | rgb);
        }
    }
}
