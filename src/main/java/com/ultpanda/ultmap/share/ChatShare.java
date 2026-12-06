package com.ultpanda.ultmap.share;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Sends waypoints and zones in chat, and picks up codes other UltMap players send.
 * Players without UltMap still see readable coordinates in the message.
 */
public final class ChatShare {
    /** Minecraft rejects chat messages and commands longer than this. */
    public static final int CHAT_LIMIT = 256;
    private static final int MAX_PENDING = 10;
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /** Codes we sent ourselves, so our own message coming back is not offered as a share. */
    private static final Deque<String> RECENTLY_SENT = new ArrayDeque<>();

    private ChatShare() {}

    public static String messageFor(Waypoint w) {
        return "[UltMap] Waypoint \"" + w.name + "\" at " + w.x + ", " + w.y + ", " + w.z + " (" + shortDim(w.dimension) + ") "
                + ShareCodes.encode(List.of(w), List.of());
    }

    public static String messageFor(SafeZone z) {
        double[] c = z.center();
        return "[UltMap] Safe zone \"" + z.name + "\" around " + Math.round(c[0]) + ", " + Math.round(c[1]) + " (" + shortDim(z.dimension) + ") "
                + ShareCodes.encode(List.of(), List.of(z));
    }

    public static boolean validPlayerName(String name) {
        return name != null && PLAYER_NAME.matcher(name).matches();
    }

    /** Length the message will have once sent (a whisper adds "msg name "). */
    public static int sentLength(String message, String whisperTo) {
        return whisperTo == null ? message.length() : message.length() + 5 + whisperTo.length();
    }

    /** Sends to everyone (whisperTo == null) or privately to one player. Returns false if it could not be sent. */
    public static boolean send(String message, String whisperTo) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || sentLength(message, whisperTo) > CHAT_LIMIT) return false;
        if (whisperTo != null && !validPlayerName(whisperTo)) return false;
        for (String code : ShareCodes.find(message)) remember(code);
        if (whisperTo == null) {
            connection.sendChat(message);
        } else {
            connection.sendCommand("msg " + whisperTo + " " + message);
        }
        return true;
    }

    private static void remember(String code) {
        RECENTLY_SENT.addLast(code);
        while (RECENTLY_SENT.size() > 20) RECENTLY_SENT.removeFirst();
    }

    /** Every chat message: look for UltMap codes and offer them in the menu. */
    public static void onChat(ClientChatReceivedEvent event) {
        String text = event.getMessage().getString();
        List<String> codes = ShareCodes.find(text);
        if (codes.isEmpty()) return;
        String from = senderName(event.getSender());
        for (String code : codes) {
            if (RECENTLY_SENT.remove(code)) continue; // our own message echoed back
            ShareCodes.Bundle bundle;
            try {
                bundle = ShareCodes.decode(code);
            } catch (IllegalArgumentException e) {
                continue; // damaged or hostile code: ignore quietly
            }
            if (MapState.PENDING_SHARES.size() >= MAX_PENDING) MapState.PENDING_SHARES.remove(0);
            MapState.PENDING_SHARES.add(new PendingShare(from, bundle));
            MapState.version++; // refresh open menus
            MapState.showBanner((from == null ? "Someone" : from) + " shared " + bundle.describe() + ". Press Y to add it.", 0xFF7FD3FF);
        }
    }

    private static String senderName(UUID sender) {
        if (sender == null) return null;
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return null;
        PlayerInfo info = connection.getPlayerInfo(sender);
        return info == null ? null : info.getProfile().name();
    }

    public static String shortDim(String id) {
        if (id == null) return "?";
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return switch (path) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "End";
            default -> path;
        };
    }
}
