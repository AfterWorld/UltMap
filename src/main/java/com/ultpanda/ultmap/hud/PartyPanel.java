package com.ultpanda.ultmap.hud;

import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.party.Party;
import com.ultpanda.ultmap.party.PartyRules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Party panel: a small list on the left edge of the screen with each party member's name, health bar,
 * distance and an arrow pointing to them. Each part can be turned off in Y &gt; Party &amp; SAO.
 *
 * Fair play: health, distance and direction only for members the game has loaded near you. Members who are
 * online but further away show "far"; members you added who are offline show "offline".
 *
 * With the SAO mod loaded the panel is off by default (SAO has its own party list with HP bars and direction
 * markers); switched on, it sits on the right edge under the minimap, clear of SAO's party list top-left.
 */
public final class PartyPanel {
    /** SAO parties hold 8, so this never needs to scroll. */
    private static final int MAX_ROWS = PartyRules.MAX_PARTY_TEAM;
    private static final int W = 110, PAD = 3, BAR_H = 3;
    private static final int OFFLINE = 0xFF7A828E, FAR = 0xFFB8C0CC;
    private static final boolean SAO_MOD = Settings.SAO_MOD;

    private PartyPanel() {}

    private record Row(String name, AbstractClientPlayer player, boolean online) {}

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        Settings s = Settings.get();
        if (self == null || mc.level == null || mc.gui.hud.isHidden() || !s.partyPanelOn()) return;

        List<Row> rows = rows();
        if (rows.isEmpty()) return;
        Font font = mc.font;
        boolean bars = s.partyPanelHealth, distance = s.partyPanelDistance, arrows = s.partyPanelArrows;
        int rowH = Draw.LINE_H + 2 + (bars ? BAR_H + 2 : 0);
        int screenW = mc.getWindow().getGuiScaledWidth(), screenH = mc.getWindow().getGuiScaledHeight();
        int h = PAD * 2 + Draw.LINE_H + 2 + rows.size() * rowH;
        int[] pos = position(screenW, screenH, h, s);
        int x = pos[0], y = pos[1];

        float partial = delta.getGameTimeDeltaPartialTick(true);
        double heading = CompassMath.heading(self.getViewYRot(partial));
        double px = Mth.lerp(partial, self.xOld, self.getX()), pz = Mth.lerp(partial, self.zOld, self.getZ());

        g.fill(x, y, x + W, y + h, 0x80000000);
        g.fill(x, y, x + 1, y + h, Party.COLOR); // accent on the left edge
        g.text(font, "Party", x + PAD + 2, y + PAD, 0xFFFFD866, true);
        int ry = y + PAD + Draw.LINE_H + 2;

        for (Row row : rows) {
            int tx = x + PAD + 2;
            AbstractClientPlayer p = row.player();
            String status;
            int nameColor;
            double hp = 1;
            if (p != null) {
                hp = Party.health(p);
                nameColor = s.partyHealthColors ? PartyRules.healthColor(hp) : Party.COLOR;
                double ox = Mth.lerp(partial, p.xOld, p.getX()), oz = Mth.lerp(partial, p.zOld, p.getZ());
                status = distance ? Draw.distance(Math.hypot(ox - px, oz - pz)) : "";
                if (arrows) {
                    double rel = CompassMath.relative(CompassMath.bearing(ox - px, oz - pz), heading);
                    Draw.arrow(g, x + W - PAD - 5, ry + 4.5f, (float) Math.toRadians(rel), 0.7f, nameColor, false);
                }
                if (hp <= 0) status = "down";
            } else if (row.online()) {
                nameColor = FAR;
                status = "far";
            } else {
                nameColor = OFFLINE;
                status = "offline";
            }

            int right = x + W - PAD - (arrows ? 12 : 0);
            int statusW = status.isEmpty() ? 0 : font.width(status);
            String name = font.plainSubstrByWidth(row.name(), right - tx - statusW - 4);
            g.text(font, name, tx, ry, nameColor, true);
            if (statusW > 0) g.text(font, status, right - statusW, ry, 0xFFC8CED8, false);

            if (bars) {
                int by = ry + Draw.LINE_H + 1, bx2 = x + W - PAD;
                g.fill(tx, by, bx2, by + BAR_H, 0xFF20242A);
                if (p != null) {
                    int fillW = (int) Math.round((bx2 - tx) * hp);
                    g.fill(tx, by, tx + fillW, by + BAR_H, PartyRules.healthColor(hp));
                }
            }
            ry += rowH;
        }
    }

    /**
     * Top-left corner of the panel. Without SAO: left edge, a third of the way down. With SAO: right edge,
     * just under the minimap if it is on the right (or above it if there is no room below), else right-middle.
     */
    static int[] position(int screenW, int screenH, int h, Settings s) {
        if (!SAO_MOD) return new int[]{4, Math.max(4, screenH / 3 - h / 2)};
        int x = screenW - W - 4;
        MinimapLayout m = MinimapLayout.compute(screenW, screenH, s);
        boolean mapOnRight = s.enabled && m.x() + m.size() / 2 > screenW / 2;
        if (!mapOnRight) return new int[]{x, Math.max(4, screenH / 2 - h / 2)};
        int below = m.y() + m.size() + m.infoHeight() + 6;
        if (below + h <= screenH - 4) return new int[]{x, below};
        int above = m.y() - 10 - h;
        return new int[]{x, Math.max(4, above)};
    }

    /** Loaded members first (nearest first), then online but far, then offline. */
    private static List<Row> rows() {
        List<Row> near = new ArrayList<>(), far = new ArrayList<>(), off = new ArrayList<>();
        for (String name : Party.onlineMembers()) {
            AbstractClientPlayer p = Party.loaded(name);
            if (p != null) near.add(new Row(name, p, true));
            else far.add(new Row(name, null, true));
        }
        LocalPlayer self = Minecraft.getInstance().player;
        if (self != null) near.sort((a, b) -> Double.compare(a.player().distanceToSqr(self), b.player().distanceToSqr(self)));
        List<String> online = Party.onlinePlayers();
        for (String name : Party.MANUAL.all()) {
            boolean isOnline = false;
            for (String o : online) isOnline |= o.equalsIgnoreCase(name);
            if (!isOnline) off.add(new Row(name, null, false));
        }
        List<Row> rows = new ArrayList<>(near);
        rows.addAll(far);
        rows.addAll(off);
        return rows.size() > MAX_ROWS ? rows.subList(0, MAX_ROWS) : rows;
    }
}
