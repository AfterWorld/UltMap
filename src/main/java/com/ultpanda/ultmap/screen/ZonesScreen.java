package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.share.ChatShare;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/** List of every safe zone in this world: rename, recolor, share, show on map, delete. */
public final class ZonesScreen extends UltScreen {
    private static final int ROW_H = 24;
    private static int scroll;
    private SafeZone confirmDelete;

    public ZonesScreen() {
        super("Safe Zones");
    }

    @Override
    protected Tab tab() {
        return Tab.ZONES;
    }

    private int listTop() {
        return TOP + 30 + MapState.PENDING_SHARES.size() * SHARE_ROW_H;
    }

    private int rowsPerPage() {
        return Math.max(1, (height - listTop() - 24) / ROW_H);
    }

    @Override
    protected void addContent() {
        button(10, TOP + 4, 120, "New (opens Map)", () -> UltScreen.open(Tab.MAP));
        button(134, TOP + 4, 70, "Codes", () -> Minecraft.getInstance().gui.setScreen(new CodesScreen(this)));
        addPendingShareButtons(TOP + 30);

        List<SafeZone> zones = MapState.ZONES.all();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, zones.size() - rowsPerPage())));
        int right = width - 10;
        int y = listTop();
        for (int i = scroll; i < zones.size() && i < scroll + rowsPerPage(); i++) {
            SafeZone zone = zones.get(i);
            int x = right - 266;
            button(x - 48, y, 46, zone.web ? "Web: ON" : "Web: off", () -> {
                zone.web = !zone.web;
                MapState.ZONES.save();
                MapState.markersChanged();
            });
            button(x, y, 52, "Rename", () -> Minecraft.getInstance().gui.setScreen(
                    new TextInputScreen(this, "Rename safe zone", zone.name, newName -> {
                        zone.name = newName;
                        MapState.ZONES.save();
                        MapState.markersChanged();
                    })));
            button(x + 54, y, 44, "Color", () -> {
                zone.color = Palette.next(zone.color);
                MapState.ZONES.save();
                MapState.markersChanged();
            });
            button(x + 100, y, 46, "Share", () -> Minecraft.getInstance().gui.setScreen(
                    new ShareScreen(this, "safe zone \"" + zone.name + "\"", ChatShare.messageFor(zone))));
            Button map = button(x + 148, y, 58, "On Map", () -> MapScreen.openFocused(zone));
            map.active = zone.dimension.equals(MapState.dimension);
            button(x + 208, y, 58, zone == confirmDelete ? "Sure?" : "Delete", () -> {
                if (confirmDelete != zone) {
                    confirmDelete = zone;
                    refresh();
                    return;
                }
                MapState.ZONES.remove(zone);
                MapState.markersChanged();
                confirmDelete = null;
            });
            y += ROW_H;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        drawPendingShares(g, TOP + 30);
        List<SafeZone> zones = MapState.ZONES.all();
        if (zones.isEmpty()) {
            String hint = "No safe zones yet. Open the Map tab and click \"New Safe Zone\".";
            g.text(font, hint, width / 2 - font.width(hint) / 2, height / 2, 0xFFE6E9EF, true);
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        int y = listTop();
        for (int i = scroll; i < zones.size() && i < scroll + rowsPerPage(); i++) {
            SafeZone zone = zones.get(i);
            g.fill(10, y + 3, 24, y + 17, 0xFF000000);
            g.fill(11, y + 4, 23, y + 16, 0xFF000000 | zone.color);
            g.text(font, zone.name, 30, y + 2, 0xFFFFFFFF, true);
            String info = prettyDimension(zone.dimension) + "  |  " + zone.points.size() + " corners";
            if (player != null && zone.dimension.equals(MapState.dimension)) {
                double[] c = zone.center();
                info += "  |  " + Math.round(Math.hypot(c[0] - player.getX(), c[1] - player.getZ())) + "m away";
            }
            g.text(font, info, 30, y + 12, 0xFF9AA3B0, false);
            y += ROW_H;
        }
        if (zones.size() > rowsPerPage()) {
            String more = "Scroll for more (" + (scroll + 1) + "-" + Math.min(zones.size(), scroll + rowsPerPage()) + " of " + zones.size() + ")";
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
