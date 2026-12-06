package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.share.ShareCodes;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Export waypoints and zones as a code to copy (Ctrl+A, Ctrl+C), or paste a code to import.
 * Codes work between friends, worlds and a Discord bot (see README for the format).
 */
public final class CodesScreen extends Screen {
    private static final int BOX_MAX = 100_000;

    private final Screen parent;
    private String exportCode = "";
    private String importText = "";
    private String status;
    private int statusColor = 0xFFB8BEC8;

    public CodesScreen(Screen parent) {
        super(Component.literal("Share codes"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = width / 2, w = Math.min(360, width - 40), left = cx - w / 2;
        int y = 40;
        addRenderableWidget(btn(left, y, 116, "Export waypoints", () -> export(MapState.WAYPOINTS.all(), List.of())));
        addRenderableWidget(btn(left + 122, y, 116, "Export zones", () -> export(List.of(), MapState.ZONES.all())));
        addRenderableWidget(btn(left + 244, y, w - 244, "Export all",
                () -> export(MapState.WAYPOINTS.all(), MapState.ZONES.all())));
        y += 26;
        EditBox out = new EditBox(font, left, y, w, 20, Component.literal("Code"));
        out.setMaxLength(BOX_MAX);
        out.setValue(exportCode);
        if (!exportCode.isEmpty()) {
            // Select everything so Ctrl+C copies the whole code.
            out.moveCursorToEnd(false);
            out.setHighlightPos(0);
            setFocused(out);
        }
        addRenderableWidget(out);

        y += 56;
        EditBox in = new EditBox(font, left, y, w, 20, Component.literal("Paste a code"));
        in.setMaxLength(BOX_MAX);
        in.setValue(importText);
        in.setResponder(v -> importText = v);
        addRenderableWidget(in);
        if (exportCode.isEmpty()) setFocused(in);
        y += 26;
        addRenderableWidget(btn(left, y, 116, "Import", this::doImport));
        addRenderableWidget(btn(left + w - 100, y, 100, "Done", this::back));
    }

    private net.minecraft.client.gui.components.Button btn(int x, int y, int w, String label, Runnable action) {
        return net.minecraft.client.gui.components.Button.builder(Component.literal(label), b -> action.run())
                .bounds(x, y, w, 20).build();
    }

    private void export(List<Waypoint> waypoints, List<SafeZone> zones) {
        if (waypoints.isEmpty() && zones.isEmpty()) {
            setStatus("Nothing to export yet.", 0xFFFF8A80);
            return;
        }
        exportCode = ShareCodes.encode(waypoints, zones);
        setStatus("Code ready (" + exportCode.length() + " characters). Press Ctrl+C to copy it.", 0xFF8FE08F);
        clearWidgets();
        init();
    }

    private void doImport() {
        List<String> codes = ShareCodes.find(importText);
        if (codes.isEmpty()) {
            setStatus("Paste a code that starts with " + ShareCodes.PREFIX, 0xFFFF8A80);
            return;
        }
        int added = 0, skipped = 0;
        try {
            for (String code : codes) {
                ShareCodes.Bundle bundle = ShareCodes.decode(code);
                int[] result = Importer.add(bundle);
                added += result[0];
                skipped += result[1];
            }
        } catch (IllegalArgumentException e) {
            setStatus(e.getMessage(), 0xFFFF8A80);
            return;
        }
        importText = "";
        setStatus("Added " + added + (skipped > 0 ? ", skipped " + skipped + " you already had." : "."), 0xFF8FE08F);
        clearWidgets();
        init();
    }

    private void setStatus(String text, int color) {
        status = text;
        statusColor = color;
    }

    private void back() {
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int cx = width / 2, w = Math.min(360, width - 40), left = cx - w / 2;
        String title = "Share codes";
        g.text(font, title, cx - font.width(title) / 2, 16, 0xFFFFFFFF, true);
        g.text(font, "Export: pick what to share, then Ctrl+C", left, 30, 0xFFB8BEC8, false);
        g.text(font, "Import: paste a code (Ctrl+V), then Import", left, 112, 0xFFB8BEC8, false);
        if (status != null) g.text(font, status, cx - font.width(status) / 2, 176, statusColor, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
