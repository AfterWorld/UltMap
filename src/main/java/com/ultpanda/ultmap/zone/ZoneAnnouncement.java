package com.ultpanda.ultmap.zone;

import java.util.Locale;

/**
 * Recognizes the server's own "entered / left a safe zone" messages (chat or action bar).
 * With custom phrases (settings.json) those are matched instead of the built-in guess.
 */
public final class ZoneAnnouncement {
    public enum Kind { ENTER, LEAVE }

    private static final String[] ZONE_WORDS = {"safe zone", "safezone", "safe-zone", "safe area", "sanctuary"};
    private static final String[] LEAVE_WORDS = {"leav", "left", "exit", "no longer"};
    private static final String[] ENTER_WORDS = {"enter", "arriv", "now in", "welcome"};

    private ZoneAnnouncement() {}

    /** @return what the message announces, or null if it isn't a safe-zone message */
    public static Kind parse(String text, String enterPhrase, String leavePhrase) {
        if (text == null || text.isEmpty() || text.length() > 300) return null;
        String t = strip(text).toLowerCase(Locale.ROOT);
        String enter = enterPhrase == null ? "" : enterPhrase.trim().toLowerCase(Locale.ROOT);
        String leave = leavePhrase == null ? "" : leavePhrase.trim().toLowerCase(Locale.ROOT);
        if (!enter.isEmpty() || !leave.isEmpty()) {
            if (!leave.isEmpty() && t.contains(leave)) return Kind.LEAVE;
            if (!enter.isEmpty() && t.contains(enter)) return Kind.ENTER;
            return null;
        }
        if (!containsAny(t, ZONE_WORDS)) return null;
        // A player chatting about safe zones ("<Steve> meet me when you enter the safe zone") isn't an announcement.
        if (t.startsWith("<") || t.contains(": ") && t.indexOf(": ") < 20 && !t.startsWith("[")) return null;
        if (containsAny(t, LEAVE_WORDS)) return Kind.LEAVE;
        if (containsAny(t, ENTER_WORDS)) return Kind.ENTER;
        return null;
    }

    private static boolean containsAny(String t, String[] words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    /** Removes § formatting codes. */
    static String strip(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§') {
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }
}
