package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.BossMarkers;
import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.party.Party;
import com.ultpanda.ultmap.party.PartyRules;
import com.ultpanda.ultmap.pk.Pk;
import com.ultpanda.ultmap.pk.PkRules;
import com.ultpanda.ultmap.share.ChatShare;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Party & SAO tab: tick who is in your party (they show green, and "Send to party" goes to them),
 * plus the SAO options: compass bar, PK colors, boss room markers and server safe-zone messages.
 * The PK button tags a player orange or red yourself (used when SAO's gem can't be read).
 * The search box filters the player list; typing a full name that isn't online offers to add it anyway.
 * "Find" opens the map on a party member, when the game has them loaded near you.
 */
public final class PartyScreen extends UltScreen {
    private static final int COL_W = 200;
    private static final int ROW = 22, LIST_ROW = 22;
    private static final int SEARCH_H = 24;
    private static final int PK_W = 44;
    private static int scroll;
    private static String query = "";
    private String message;
    private EditBox searchBox;
    /** The search text changed: rebuild the rows on the next frame (never from inside the text box's own event). */
    private boolean rowsDirty, keepSearchFocus;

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
        return TOP + 20 + SEARCH_H;
    }

    private int rowsPerPage() {
        return Math.max(1, (height - listTop() - 26) / LIST_ROW);
    }

    /**
     * Online players first, then party members you added who are offline, filtered by the search box.
     * A full player name that matches nobody comes first, so you can add someone who isn't online.
     */
    private static List<String> rows() {
        List<String> all = new ArrayList<>(Party.onlinePlayers());
        for (String n : Party.MANUAL.all()) {
            if (!containsIgnoreCase(all, n)) all.add(n);
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return all;
        List<String> rows = new ArrayList<>();
        for (String n : all) if (n.toLowerCase(Locale.ROOT).contains(q)) rows.add(n);
        String typed = query.trim();
        if (ChatShare.validPlayerName(typed) && !containsIgnoreCase(rows, typed)) rows.add(0, typed);
        return rows;
    }

    private static boolean containsIgnoreCase(List<String> list, String name) {
        for (String s : list) if (s.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static boolean isOnline(String name) {
        return containsIgnoreCase(Party.onlinePlayers(), name);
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
        y = toggle(left, y, "Party health colors", st -> st.partyHealthColors, st -> st.partyHealthColors = !st.partyHealthColors);
        y = toggle(left, y, "PK colors (nearby players)", st -> st.pkColors, st -> st.pkColors = !st.pkColors);
        button(left, y, COL_W, "Party alerts: " + (s.partyAlertPercent <= 0 ? "OFF" : "HP " + s.partyAlertPercent + "% + online"),
                () -> change(Settings::cyclePartyAlert));
        y += ROW;
        int small = (COL_W - 6) / 4;
        smallToggle(left, y, small, "Panel", Settings::partyPanelOn, Settings::togglePartyPanel);
        smallToggle(left + (small + 2), y, small, "HP bars", st -> st.partyPanelHealth, st -> st.partyPanelHealth = !st.partyPanelHealth)
                .active = s.partyPanelOn();
        smallToggle(left + 2 * (small + 2), y, small, "Distance", st -> st.partyPanelDistance, st -> st.partyPanelDistance = !st.partyPanelDistance)
                .active = s.partyPanelOn();
        smallToggle(left + 3 * (small + 2), y, small, "Arrows", st -> st.partyPanelArrows, st -> st.partyPanelArrows = !st.partyPanelArrows)
                .active = s.partyPanelOn();
        y += ROW;
        y = toggle(left, y, "Server safe-zone messages", st -> st.serverZoneMessages, st -> st.serverZoneMessages = !st.serverZoneMessages);
        y = toggle(left, y, "Auto boss room markers", st -> st.autoMarkBossRooms, st -> st.autoMarkBossRooms = !st.autoMarkBossRooms);
        Button boss = button(left, y, COL_W, "Boss = mob I'm aiming at", this::teach);
        boss.active = !standalone();

        if (standalone()) return;
        addSearchBox();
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
            AbstractClientPlayer loaded = Party.loaded(name);
            Button find = button(right - 74 - 4 - 36, ly, 36, "Find", () -> {
                AbstractClientPlayer now = Party.loaded(name);
                if (now != null) MapScreen.openFocused(now);
            });
            find.active = loaded != null;
            find.visible = isOnline(name);
            PkRules.Status tag = Pk.TAGS.get(name);
            Button pk = Button.builder(Component.literal(tag.flagged() ? (tag == PkRules.Status.RED ? "Red" : "Orange") : "PK")
                            .withColor((tag.flagged() ? tag.color : 0xFF9AA3B0) & 0xFFFFFF),
                    btn -> {
                        Pk.TAGS.cycle(name);
                        MapState.minimapDirty = true;
                        refresh();
                    }).bounds(right - 74 - 4 - 36 - 4 - PK_W, ly, PK_W, BUTTON_H).build();
            pk.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    "Your own PK tag: none, orange, red. Shown on the map when SAO's gem can't be read.")));
            addRenderableWidget(pk);
            ly += LIST_ROW;
        }
    }

    private void addSearchBox() {
        int x = listX(), w = width - 10 - x;
        searchBox = new EditBox(font, x, TOP + 18, w, BUTTON_H - 2, Component.literal("Search players"));
        searchBox.setMaxLength(16);
        searchBox.setHint(Component.literal("Search or type a name to add"));
        searchBox.setValue(query);
        searchBox.setResponder(v -> {
            query = v;
            scroll = 0;
            rowsDirty = true;
        });
        addRenderableWidget(searchBox);
        if (keepSearchFocus) {
            keepSearchFocus = false;
            setFocused(searchBox);
            searchBox.setFocused(true);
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

    /** A narrow toggle: green label when on, gray when off. */
    private Button smallToggle(int x, int y, int w, String label, Function<Settings, Boolean> read, Consumer<Settings> flip) {
        boolean on = read.apply(Settings.get());
        Button b = Button.builder(Component.literal(label).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                btn -> change(flip)).bounds(x, y, w, BUTTON_H).build();
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "Party panel" + (label.equals("Panel") ? "" : ": " + label) + " " + (on ? "ON" : "OFF") + ". Click to switch."
                        + (Settings.SAO_MOD && label.equals("Panel") ? " SAO shows its own party list, so this is off by default." : ""))));
        addRenderableWidget(b);
        return b;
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
        if (rowsDirty) {
            rowsDirty = false;
            keepSearchFocus = searchBox != null && searchBox.isFocused();
            refresh();
        }
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        Settings s = Settings.get();
        int left = Math.max(10, width / 2 - COL_W - 6);
        g.text(font, "SAO", left, TOP + 8, 0xFFFFD866, true);
        int y = TOP + 20 + 10 * ROW + 4;
        y = wrap(g, "Boss Room drops where you first see a floor boss, or a boss bar appears in a labyrinth. "
                + s.bossEntities.size() + " bosses known.", left, y, 0xFF9AA3B0);
        if (message != null) wrap(g, message, left, y + 4, 0xFF8FE08F);

        if (standalone()) return;
        int lx = listX();
        g.text(font, "Party (green on the map)", lx, TOP + 6, 0xFFFFD866, true);
        List<String> rows = rows();
        if (rows.isEmpty()) {
            g.text(font, query.isBlank() ? "Nobody else is online." : "No player matches.", lx, listTop() + 6, 0xFF9AA3B0, false);
        }
        int ly = listTop();
        int nameW = width - 10 - 74 - 4 - 36 - 4 - PK_W - 4 - lx;
        for (int i = scroll; i < rows.size() && i < scroll + rowsPerPage(); i++) {
            String name = rows.get(i);
            boolean member = Party.isMember(name);
            boolean online = isOnline(name);
            AbstractClientPlayer loaded = Party.loaded(name);
            String suffix = "";
            int color = online ? 0xFFFFFFFF : 0xFF7A828E;
            if (member) {
                color = online ? Party.COLOR : 0xFF5C8F63;
                if (loaded != null) {
                    double h = Party.health(loaded);
                    suffix = " " + Math.round(h * 100) + "%";
                    if (s.partyHealthColors) color = PartyRules.healthColor(h);
                } else if (!online) {
                    suffix = " (offline)";
                }
            } else if (!online) {
                suffix = " (offline)";
            } else if (loaded != null) {
                int pkColor = Pk.color(loaded); // orange / red name for flagged players near you
                if (pkColor != 0) color = pkColor;
            }
            String text = font.plainSubstrByWidth(name, Math.max(20, nameW - font.width(suffix))) + suffix;
            g.text(font, text, lx, ly + 6, color, true);
            ly += LIST_ROW;
        }
        String hint = "Find and PK colors work for players near you. Middle-click the map to rally.";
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
