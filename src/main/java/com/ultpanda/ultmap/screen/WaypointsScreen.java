package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.hud.Draw;
import com.ultpanda.ultmap.share.ChatShare;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.List;

/** List of every waypoint in this world: add, edit, share, hide, show on map, delete. */
public final class WaypointsScreen extends UltScreen {
    private static final int ROW_H = 24;
    private static int scroll;
    private Waypoint confirmDelete;

    public WaypointsScreen() {
        super("Waypoints");
    }

    @Override
    protected Tab tab() {
        return Tab.WAYPOINTS;
    }

    private int listTop() {
        return TOP + 30 + MapState.PENDING_SHARES.size() * SHARE_ROW_H;
    }

    private int rowsPerPage() {
        return Math.max(1, (height - listTop() - 24) / ROW_H);
    }

    @Override
    protected void addContent() {
        button(10, TOP + 4, 150, "Add at My Position (B)", this::addAtPlayer);
        button(164, TOP + 4, 70, "Codes", () -> Minecraft.getInstance().gui.setScreen(new CodesScreen(this)));
        addPendingShareButtons(TOP + 30);

        List<Waypoint> list = MapState.WAYPOINTS.all();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rowsPerPage())));
        int right = width - 10;
        int y = listTop();
        for (int i = scroll; i < list.size() && i < scroll + rowsPerPage(); i++) {
            Waypoint w = list.get(i);
            int x = right - 262;
            button(x, y, 40, "Edit", () -> Minecraft.getInstance().gui.setScreen(new WaypointEditScreen(this, w, false)));
            button(x + 42, y, 46, "Share", () -> Minecraft.getInstance().gui.setScreen(
                    new ShareScreen(this, "waypoint \"" + w.name + "\"", ChatShare.messageFor(w))));
            button(x + 90, y, 46, w.hidden ? "Show" : "Hide", () -> {
                w.hidden = !w.hidden;
                MapState.WAYPOINTS.save();
                MapState.markersChanged();
            });
            Button map = button(x + 138, y, 62, "On Map", () -> MapScreen.openFocused(w));
            map.active = w.dimension.equals(MapState.dimension);
            button(x + 202, y, 60, w == confirmDelete ? "Sure?" : "Delete", () -> {
                if (confirmDelete != w) {
                    confirmDelete = w;
                    refresh();
                    return;
                }
                MapState.WAYPOINTS.remove(w);
                MapState.markersChanged();
                confirmDelete = null;
            });
            y += ROW_H;
        }
    }

    private void addAtPlayer() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        Waypoint w = new Waypoint();
        int count = MapState.WAYPOINTS.all().size();
        w.name = "Waypoint " + (count + 1);
        w.dimension = MapState.dimension;
        w.x = Mth.floor(p.getX());
        w.y = Mth.floor(p.getY());
        w.z = Mth.floor(p.getZ());
        w.color = Palette.byIndex(count + 1);
        Minecraft.getInstance().gui.setScreen(new WaypointEditScreen(this, w, true));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        drawPendingShares(g, TOP + 30);
        List<Waypoint> list = MapState.WAYPOINTS.all();
        if (list.isEmpty()) {
            String hint = "No waypoints yet. Press B in game, right-click the map, or use the button above.";
            g.text(font, hint, width / 2 - font.width(hint) / 2, height / 2, 0xFFE6E9EF, true);
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        int y = listTop();
        for (int i = scroll; i < list.size() && i < scroll + rowsPerPage(); i++) {
            Waypoint w = list.get(i);
            Draw.waypointIcon(g, font, w, 18, y + 10);
            int nameColor = w.hidden ? 0xFF8A8F98 : 0xFFFFFFFF;
            String name = w.name + (w.hidden ? "  (hidden)" : "");
            g.text(font, name, 32, y + 2, nameColor, true);
            String info = prettyDimension(w.dimension) + "  |  " + w.x + ", " + w.y + ", " + w.z;
            if (player != null && w.dimension.equals(MapState.dimension)) {
                info += "  |  " + Draw.distance(w.distanceTo(player.getX(), player.getY(), player.getZ())) + " away";
            }
            g.text(font, info, 32, y + 12, 0xFF9AA3B0, false);
            y += ROW_H;
        }
        if (list.size() > rowsPerPage()) {
            String more = "Scroll for more (" + (scroll + 1) + "-" + Math.min(list.size(), scroll + rowsPerPage()) + " of " + list.size() + ")";
            g.text(font, more, 10, height - 16, 0xFF9AA3B0, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int before = scroll;
        scroll = Math.max(0, scroll - (int) Math.signum(scrollY));
        if (scroll != before) refresh();
        return true;
    }
}
