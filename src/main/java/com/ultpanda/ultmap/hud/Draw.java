package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.data.Waypoint;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Small drawing helpers built only on fill(), blit() and the pose stack. */
public final class Draw {
    /** Height of one line of Minecraft's font. */
    public static final int LINE_H = 9;

    private Draw() {}

    /**
     * Player arrow centered on (cx, cy), pointing where the player looks.
     * Minecraft yaw 180 = north = up on a north-up map.
     */
    public static void playerArrow(GuiGraphicsExtractor g, float cx, float cy, float yawDegrees, float scale) {
        arrow(g, cx, cy, (float) Math.toRadians(yawDegrees + 180f), scale, 0xFFFFFFFF, true);
    }

    /** Arrow pointing in direction {@code angle} (0 = up, clockwise, radians). */
    public static void arrow(GuiGraphicsExtractor g, float cx, float cy, float angle, float scale, int color, boolean notch) {
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate(angle);
        g.pose().scale(scale, scale);
        triangle(g, 0xFF000000, 1, false);  // outline
        triangle(g, color, 0, notch);
        g.pose().popMatrix();
    }

    /** Arrow pointing up (toward -y), tip at y = -5, built from horizontal bars. */
    private static void triangle(GuiGraphicsExtractor g, int color, int grow, boolean notch) {
        for (int row = -grow; row <= 8 + grow; row++) {
            int y = -5 + row;
            int half = Math.max(0, (row + 1) / 2) + grow;
            if (notch && row >= 6) {
                // notch in the base so it reads as an arrow, not a triangle
                g.fill(-half, y, -1, y + 1, color);
                g.fill(1, y, half + 1, y + 1, color);
            } else {
                g.fill(-half, y, half + 1, y + 1, color);
            }
        }
    }

    /** A straight line of the given thickness between two GUI points. */
    public static void line(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, int thickness, int color) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.5f) return;
        g.pose().pushMatrix();
        g.pose().translate(x1, y1);
        g.pose().rotate((float) Math.atan2(dy, dx));
        int t = Math.max(1, thickness);
        g.fill(0, -t / 2, Math.round(len), -t / 2 + t, color);
        g.pose().popMatrix();
    }

    /** Hollow rectangle. */
    public static void frame(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1, y1, x2, y1 + 1, color);
        g.fill(x1, y2 - 1, x2, y2, color);
        g.fill(x1, y1, x1 + 1, y2, color);
        g.fill(x2 - 1, y1, x2, y2, color);
    }

    /** A player's face (with hat layer) centered on (cx, cy), {@code size} GUI pixels wide, with a dark border. */
    public static void head(GuiGraphicsExtractor g, AbstractClientPlayer player, int cx, int cy, int size) {
        head(g, player, cx, cy, size, 0xFF000000);
    }

    /** Same, with a chosen border color (the minimap uses a light one for players beyond its edge). */
    public static void head(GuiGraphicsExtractor g, AbstractClientPlayer player, int cx, int cy, int size, int border) {
        Identifier skin = player.getSkin().body().texturePath();
        int x = cx - size / 2, y = cy - size / 2;
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, border);
        g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 8f, 8f, size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 40f, 8f, size, size, 8, 8, 64, 64, 0xFFFFFFFF);
    }

    /** Small dark "+N" bubble, e.g. for players hidden behind a grouped head. */
    public static void countBubble(GuiGraphicsExtractor g, Font font, int x, int y, int count) {
        String text = "+" + count;
        int w = font.width(text);
        g.fill(x - 1, y - 1, x + w + 4, y + LINE_H + 1, 0xFF000000);
        g.fill(x, y, x + w + 3, y + LINE_H, 0xFF2B2F36);
        g.text(font, text, x + 2, y + 1, 0xFFFFFFFF, false);
    }

    private static final String[] SKULL = {
            "..#####..",
            ".#######.",
            "#########",
            "##..#..##",
            "##..#..##",
            "#########",
            ".###.###.",
            "..#.#.#..",
            "..#####.."};
    private static final String[] FLAG = {
            "#........",
            "######...",
            "########.",
            "#########",
            "########.",
            "######...",
            "#........",
            "#........",
            "##......."};
    private static final String[] GATE = {
            "#.#.#.#.#",
            "#########",
            "#########",
            "###...###",
            "##.....##",
            "##.....##",
            "##.....##",
            "##.....##",
            "##.....##"};

    /** Colored square with the waypoint's initials (or its boss / labyrinth icon), centered on (cx, cy). */
    public static void waypointIcon(GuiGraphicsExtractor g, Font font, Waypoint w, int cx, int cy) {
        String[] bitmap = Waypoint.ICON_BOSS.equals(w.icon) ? SKULL : Waypoint.ICON_LABYRINTH.equals(w.icon) ? GATE
                : Waypoint.ICON_RALLY.equals(w.icon) ? FLAG : null;
        if (bitmap != null) {
            int x1 = cx - 6, y1 = cy - 6;
            g.fill(x1 - 1, y1 - 1, x1 + 14, y1 + 14, 0xFF000000);
            g.fill(x1, y1, x1 + 13, y1 + 13, 0xFF000000 | w.color);
            bitmap(g, bitmap, x1 + 2, y1 + 2, textColorOn(w.color));
            return;
        }
        String text = w.initials();
        int half = Math.max(5, (font.width(text) + 4) / 2);
        int x1 = cx - half, y1 = cy - 5, x2 = cx + half + 1, y2 = cy + 6;
        g.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xFF000000);
        g.fill(x1, y1, x2, y2, 0xFF000000 | w.color);
        g.text(font, text, cx - font.width(text) / 2 + 1, cy - 3, textColorOn(w.color), false);
    }

    /** Draws '#' cells of a small pixel picture, one GUI pixel each. */
    public static void bitmap(GuiGraphicsExtractor g, String[] rows, int x, int y, int color) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            int start = -1;
            for (int c = 0; c <= row.length(); c++) {
                boolean on = c < row.length() && row.charAt(c) == '#';
                if (on && start < 0) start = c;
                if (!on && start >= 0) {
                    g.fill(x + start, y + r, x + c, y + r + 1, color);
                    start = -1;
                }
            }
        }
    }

    /**
     * NPC marker centered on (cx, cy): a small cyan diamond, or a bigger green gem with a white glint for
     * quest givers (like the gem SAO floats above their heads).
     */
    public static void npc(GuiGraphicsExtractor g, int cx, int cy, boolean quest) {
        int r = quest ? 4 : 3;
        diamond(g, cx, cy, r + 1, 0xFF000000);
        diamond(g, cx, cy, r, quest ? com.ultpanda.ultmap.npc.Npcs.QUEST_COLOR : com.ultpanda.ultmap.npc.Npcs.COLOR);
        if (quest) g.fill(cx - 1, cy - 2, cx, cy - 1, 0xFFFFFFFF);
    }

    private static void diamond(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int half = r - Math.abs(dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    /** Round dot (radius 2 or 3) with a dark outline, for players in "Dots" mode and on the compass bar. */
    public static void dot(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
        disc(g, cx, cy, radius + 1, 0xFF000000);
        disc(g, cx, cy, radius, color);
    }

    private static void disc(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.floor(Math.sqrt(r * r + 0.6 * r - dy * dy));
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    /** Black text on light colors, white text on dark ones. */
    public static int textColorOn(int rgb) {
        int r = (rgb >> 16) & 0xFF, gr = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return (r * 299 + gr * 587 + b * 114) / 1000 > 150 ? 0xFF000000 : 0xFFFFFFFF;
    }

    public static String distance(double blocks) {
        if (blocks >= 10_000) return String.format("%.1fk m", blocks / 1000.0);
        return Math.round(blocks) + "m";
    }
}
