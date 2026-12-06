package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.party.Party;
import com.ultpanda.ultmap.share.ChatShare;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Send a waypoint or zone to everyone in chat, or whisper it to one player. */
public final class ShareScreen extends Screen {
    private final Screen parent;
    private final String what;
    private final String message;
    private String player = "";

    public ShareScreen(Screen parent, String what, String message) {
        super(Component.literal("Share"));
        this.parent = parent;
        this.what = what;
        this.message = message;
    }

    @Override
    protected void init() {
        int cx = width / 2, y = height / 2 - 20;
        boolean fitsPublic = ChatShare.sentLength(message, null) <= ChatShare.CHAT_LIMIT;

        int members = Party.onlineMembers().size();
        Button party = Button.builder(Component.literal(members == 0 ? "Send to my party (nobody online)"
                        : "Send to my party (" + members + " online)"), b -> sendToParty())
                .bounds(cx - 120, y - 24, 240, 20).build();
        party.active = members > 0 && ChatShare.fitsForParty(message);
        addRenderableWidget(party);

        Button everyone = Button.builder(Component.literal("Send to everyone in chat"), b -> send(null))
                .bounds(cx - 120, y, 240, 20).build();
        everyone.active = fitsPublic;
        addRenderableWidget(everyone);

        y += 34;
        EditBox name = new EditBox(font, cx - 120, y, 140, 20, Component.literal("Player name"));
        name.setMaxLength(16);
        name.setValue(player);
        name.setResponder(v -> {
            player = v.trim();
        });
        addRenderableWidget(name);
        Button whisper = Button.builder(Component.literal("Whisper to them"), b -> send(player))
                .bounds(cx + 24, y, 96, 20).build();
        whisper.active = fitsPublic;
        addRenderableWidget(whisper);

        y += 34;
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> back()).bounds(cx - 50, y, 100, 20).build());
    }

    private void send(String whisperTo) {
        if (whisperTo != null && !ChatShare.validPlayerName(whisperTo)) {
            MapState.showBanner("Type the player's exact name first.", 0xFFFF8A80);
            return;
        }
        if (ChatShare.send(message, whisperTo)) {
            MapState.showBanner("Shared " + what + (whisperTo == null ? " in chat" : " with " + whisperTo), 0xFF7FD3FF);
            Minecraft.getInstance().gui.setScreen(null);
        } else {
            MapState.showBanner("Couldn't send that. It may be too long for chat.", 0xFFFF8A80);
        }
    }

    private void sendToParty() {
        int sent = ChatShare.sendToParty(message);
        if (sent > 0) {
            MapState.showBanner("Sharing " + what + " with " + sent + " party member" + (sent == 1 ? "" : "s"), 0xFF8FE08F);
            Minecraft.getInstance().gui.setScreen(null);
        } else {
            MapState.showBanner("Couldn't send that to your party.", 0xFFFF8A80);
        }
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
        int cx = width / 2, y = height / 2 - 20;
        String title = "Share " + what;
        g.text(font, title, cx - font.width(title) / 2, y - 62, 0xFFFFFFFF, true);
        String warn = "\"Everyone\" shows these coordinates to the whole server.";
        g.text(font, warn, cx - font.width(warn) / 2, y - 44, 0xFFFFD866, false);
        g.text(font, "Or send it privately:", cx - 120, y + 23, 0xFFB8BEC8, false);
        if (ChatShare.sentLength(message, null) > ChatShare.CHAT_LIMIT) {
            String tooLong = "Too big for chat. Use the Codes button and send the code another way.";
            g.text(font, tooLong, cx - font.width(tooLong) / 2, y + 96, 0xFFFF8A80, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
