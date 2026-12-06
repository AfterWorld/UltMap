package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.data.WorldKeys;
import com.ultpanda.ultmap.web.WebMapSync;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Connect UltMap to the friends' web map: address, upload token, and what to share. */
public final class WebMapScreen extends Screen {
    private final Screen parent;
    private String testResult;

    public WebMapScreen(Screen parent) {
        super(Component.literal("Web map"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Settings s = Settings.get();
        int w = 260, left = width / 2 - w / 2, y = 44;

        EditBox url = new EditBox(font, left, y, w, 20, Component.literal("Map address"));
        url.setMaxLength(200);
        url.setValue(s.webMapUrl);
        url.setResponder(v -> {
            s.webMapUrl = v.trim();
            Settings.save();
            WebMapSync.reset();
        });
        addRenderableWidget(url);
        y += 34;

        EditBox token = new EditBox(font, left, y, w, 20, Component.literal("Upload token"));
        token.setMaxLength(100);
        token.setValue(s.webMapToken);
        token.setResponder(v -> {
            s.webMapToken = v.trim();
            Settings.save();
            WebMapSync.reset();
        });
        addRenderableWidget(token);
        y += 28;

        boolean inWorld = Minecraft.getInstance().level != null;
        String here = inWorld ? WorldKeys.current() : "";
        Button bind = btn(left, y, w, s.webMapServer.isBlank() ? "Use this server for the web map"
                : "Bound to: " + s.webMapServer + (here.equals(s.webMapServer) ? "" : "  (use this one instead)"), () -> {
            s.webMapServer = here;
            Settings.save();
            WebMapSync.reset();
            rebuild();
        });
        bind.active = inWorld && here.startsWith("server_") && !here.equals(s.webMapServer);
        addRenderableWidget(bind);
        y += 24;

        addRenderableWidget(btn(left, y, w / 2 - 2, "Web map: " + (s.webMapEnabled ? "ON" : "OFF"), () -> {
            s.webMapEnabled = !s.webMapEnabled;
            Settings.save();
            rebuild();
        }));
        addRenderableWidget(btn(left + w / 2 + 2, y, w / 2 - 2, "Test connection", () -> {
            testResult = "Testing...";
            WebMapSync.test(r -> testResult = r);
        }));
        y += 24;
        addRenderableWidget(btn(left, y, w, "Upload what I explore: " + (s.webMapUploadExploration ? "ON" : "OFF"), () -> {
            s.webMapUploadExploration = !s.webMapUploadExploration;
            Settings.save();
            rebuild();
        }));
        y += 24;
        addRenderableWidget(btn(left, y, w, "Share my live position: " + (s.webMapSharePosition ? "ON" : "OFF"), () -> {
            s.webMapSharePosition = !s.webMapSharePosition;
            Settings.save();
            rebuild();
        }));
        y += 30;
        addRenderableWidget(btn(left + w / 2 - 50, y, 100, "Done", this::back));
    }

    private Button btn(int x, int y, int w, String label, Runnable action) {
        return Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build();
    }

    private void rebuild() {
        clearWidgets();
        init();
    }

    private void back() {
        MapState.version++; // re-send web markers with the new settings
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int w = 260, left = width / 2 - w / 2;
        String title = "Friends' web map";
        g.text(font, title, width / 2 - font.width(title) / 2, 14, 0xFFFFFFFF, true);
        g.text(font, "Map address", left, 34, 0xFFB8BEC8, false);
        g.text(font, "Upload token (from the map owner, keep it private)", left, 68, 0xFFB8BEC8, false);
        String status = "Status: " + WebMapSync.status();
        g.text(font, status, width / 2 - font.width(status) / 2, height - 34, 0xFF9AA3B0, false);
        if (testResult != null) g.text(font, testResult, width / 2 - font.width(testResult) / 2, height - 22, 0xFF8FE08F, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
