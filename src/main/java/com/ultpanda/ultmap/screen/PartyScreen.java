package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.BossMarkers;
import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.party.Party;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Party & SAO tab: tick who is in your party (they show green, and "Send to party" goes to them),
 * plus the SAO options: compass bar, boss / labyrinth markers and server safe-zone messages.
 */
public final class PartyScreen extends UltScreen {
    private static final int COL_W = 200;
    private static final int ROW = 22, LIST_ROW = 22;
    private static int scroll;
    private String message;

    public PartyScreen() {
        super("Party & SAO");
    }

    @Override
    protected Tab tab() {
        return Tab.PARTY;
    }

    private int listX() {
        return width / 2 + 6;
    }

    private int listTop() {
        return TOP + 20;
    }

    private int rowsPerPage() {
        return Math.max(1, (height - listTop() - 26) / LIST_ROW);
    }

    /** Online players first, then party members you added who are offline. */
    private static List<String> rows() {
        List<String> rows = new ArrayList<>(Party.onlinePlayers());
        for (String n : Party.MANUAL.all()) {
            boolean listed = false;
            for (String r : rows) listed |= r.equalsIgnoreCase(n);
            if (!listed) rows.add(n);
        }
        return rows;
    }

    @Override
    protected void addContent() {
        Settings s = Settings.get();
        int left = Math.max(10, width / 2 - COL_W - 6);
        int y = TOP + 20;
        y = toggle(left, y, "Compass bar", st -> st.compassBar, st -> st.compassBar = !st.compassBar);
        y = toggle(left, y, "Scoreboard team = party", st -> st.partyFromTeams, st -> st.partyFromTeams = !st.partyFromTeams);
        button(left, y, COL_W, "Accept shares from: " + (s.sharesFromPartyOnly ? "Party only" : "Everyone"),
                () -> change(st -> st.sharesFromPartyOnly = !st.sharesFromPartyOnly));
        y += ROW;
        y = toggle(left, y, "Server safe-zone messages", st -> st.serverZoneMessages, st -> st.serverZoneMessages = !st.serverZoneMessages);
        y = toggle(left, y, "Auto boss & labyrinth markers", st -> st.autoMarkBossRooms, st -> st.autoMarkBossRooms = !st.autoMarkBossRooms);
        Button boss = button(left, y, COL_W, "Boss = mob I'm aiming at", this::teach);
        boss.active = !standalone();

        if (standalone()) return;
        List<String> rows = rows();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - rowsPerPage())));
        int right = width - 10;
        int ly = listTop();
        for (int i = scroll; i < rows.size() && i < scroll + rowsPerPage(); i++) {
            String name = rows.get(i);
            boolean manual = Party.MANUAL.has(name);
            boolean team = !manual && Party.isMember(name);
            Button b = button(right - 74, ly, 74, manual ? "In party" : team ? "Team" : "Add", () -> {
                Party.MANUAL.toggle(name);
                MapState.version++;
            });
            b.active = !team;
            ly += LIST_ROW;
        }
    }

    private void teach() {
        message = BossMarkers.teachBoss();
        refresh();
    }

    private int toggle(int x, int y, String label, Function<Settings, Boolean> read, Consumer<Settings> flip) {
        boolean on = read.apply(Settings.get());
        button(x, y, COL_W, label + ": " + (on ? "ON" : "OFF"), () -> change(flip));
        return y + ROW;
    }

    private void change(Consumer<Settings> edit) {
        edit.accept(Settings.get());
        Settings.save();
        MapState.minimapDirty = true;
        refresh();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX()) {
            scroll = Math.max(0, scroll - (int) Math.signum(scrollY));
            refresh();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        Settings s = Settings.get();
        int left = Math.max(10, width / 2 - COL_W - 6);
        g.text(font, "SAO", left, TOP + 8, 0xFFFFD866, true);
        int y = TOP + 20 + 6 * ROW + 4;
        y = wrap(g, "Boss Room drops where you first see a floor boss, or a boss bar appears in a labyrinth. "
                + "Labyrinth drops where you entered it. " + s.bossEntities.size() + " bosses known.", left, y, 0xFF9AA3B0);
        if (message != null) wrap(g, message, left, y + 4, 0xFF8FE08F);

        if (standalone()) return;
        int lx = listX();
        g.text(font, "Party (green on the map)", lx, TOP + 8, 0xFFFFD866, true);
        List<String> rows = rows();
        if (rows.isEmpty()) {
            g.text(font, "Nobody else is online.", lx, listTop() + 6, 0xFF9AA3B0, false);
            return;
        }
        int ly = listTop();
        for (int i = scroll; i < rows.size() && i < scroll + rowsPerPage(); i++) {
            String name = rows.get(i);
            boolean member = Party.isMember(name);
            g.text(font, name, lx, ly + 6, member ? Party.COLOR : 0xFFFFFFFF, true);
            ly += LIST_ROW;
        }
        String hint = "Shares: Waypoints tab > Share > Send to my party.";
        g.text(font, hint, lx, height - 16, 0xFF9AA3B0, false);
    }

    private int wrap(GuiGraphicsExtractor g, String text, int x, int y, int color) {
        for (var line : font.split(net.minecraft.network.chat.Component.literal(text), COL_W)) {
            g.text(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }
}
