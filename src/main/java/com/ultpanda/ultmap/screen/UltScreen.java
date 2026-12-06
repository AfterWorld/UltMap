package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.share.PendingShare;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The Y menu: one screen per tab (Map, Safe Zones, Waypoints, Party & SAO, Settings) sharing a tab bar. */
public abstract class UltScreen extends Screen {
    public enum Tab {
        MAP("Map"), ZONES("Safe Zones"), WAYPOINTS("Waypoints"), PARTY("Party & SAO"), SETTINGS("Settings");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    protected static final int TAB_Y = 6;
    protected static final int BUTTON_H = 20;
    /** First y below the tab bar where a screen's own content can start. */
    protected static final int TOP = 32;

    private static Tab lastTab = Tab.MAP;
    private int seenVersion = -1;
    /** Set when opened from the Mods menu: no tabs, and Close goes back there. */
    protected final Screen parent;

    protected UltScreen(String title) {
        this(title, null);
    }

    protected UltScreen(String title, Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    /** True when there is no world (e.g. opened from the Mods menu), so only settings make sense. */
    protected boolean standalone() {
        return parent != null || Minecraft.getInstance().level == null;
    }

    protected abstract Tab tab();

    protected abstract void addContent();

    /** Opens the tab the player used last. */
    public static void open() {
        open(lastTab);
    }

    public static void open(Tab tab) {
        Minecraft.getInstance().gui.setScreen(create(tab));
    }

    private static Screen create(Tab tab) {
        return switch (tab) {
            case MAP -> new MapScreen();
            case ZONES -> new ZonesScreen();
            case WAYPOINTS -> new WaypointsScreen();
            case PARTY -> new PartyScreen();
            case SETTINGS -> new SettingsScreen();
        };
    }

    @Override
    protected void init() {
        seenVersion = MapState.version;
        addTabs();
        addContent();
    }

    /** Rebuilds all buttons, e.g. after something in a list changed. */
    protected void refresh() {
        clearWidgets();
        init();
    }

    private void addTabs() {
        if (standalone()) {
            addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                    .bounds(width - 56, TAB_Y, 50, BUTTON_H).build());
            return;
        }
        lastTab = tab();
        int x = 6;
        for (Tab t : Tab.values()) {
            Button b = Button.builder(Component.literal(t.label), btn -> open(t)).bounds(x, TAB_Y, 76, BUTTON_H).build();
            b.active = t != tab();
            addRenderableWidget(b);
            x += 78;
        }
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(width - 56, TAB_Y, 50, BUTTON_H).build());
    }

    /** Rebuild if zones or waypoints changed while another screen (like an editor) was open. */
    protected void refreshIfChanged() {
        if (seenVersion != MapState.version) refresh();
    }

    protected Button button(int x, int y, int w, String label, Runnable action) {
        Button b = Button.builder(Component.literal(label), btn -> action.run()).bounds(x, y, w, BUTTON_H).build();
        addRenderableWidget(b);
        return b;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        refreshIfChanged();
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (parent != null) {
            Minecraft.getInstance().gui.setScreen(parent);
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ shared-in-chat rows

    protected static final int SHARE_ROW_H = 22;

    /** Buttons for waypoints/zones other players shared in chat. Returns the y below them. */
    protected int addPendingShareButtons(int y) {
        int right = width - 10;
        for (PendingShare share : new java.util.ArrayList<>(MapState.PENDING_SHARES)) {
            button(right - 116, y, 56, "Add", () -> {
                int[] r = Importer.add(share.bundle());
                MapState.PENDING_SHARES.remove(share);
                MapState.version++;
                MapState.showBanner(r[0] > 0 ? "Added " + share.bundle().describe() : "You already have that.", 0xFF8FE08F);
            });
            button(right - 58, y, 58, "Ignore", () -> {
                MapState.PENDING_SHARES.remove(share);
                MapState.version++;
            });
            y += SHARE_ROW_H;
        }
        return y;
    }

    protected int drawPendingShares(GuiGraphicsExtractor g, int y) {
        for (PendingShare share : MapState.PENDING_SHARES) {
            String who = share.from() == null ? "Someone" : share.from();
            g.fill(6, y - 1, width - 6, y + SHARE_ROW_H - 3, 0x60204060);
            g.text(font, who + " shared " + share.bundle().describe(), 12, y + 5, 0xFF7FD3FF, true);
            y += SHARE_ROW_H;
        }
        return y;
    }

    protected static String prettyDimension(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        if (path.equals("overworld")) return "Overworld";
        if (path.equals("the_nether")) return "Nether";
        if (path.equals("the_end")) return "End";
        String spaced = path.replace('_', ' ');
        return spaced.isEmpty() ? id : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
