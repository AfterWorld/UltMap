package com.ultpanda.ultmap.pk;

import java.util.Locale;

/**
 * Pure rules for PK (player-killer) colors: SAO's gem over a player's head is green, orange or red.
 * No game classes here, so the mapping is easy to check by reading.
 */
public final class PkRules {
    /** SAO's own gem colors (sampled from its cursor code), with full alpha. */
    public static final int GREEN = 0xFF45D46C, ORANGE = 0xFFF2C230, RED = 0xFFE0284C;

    public enum Status {
        /** Unknown: SAO isn't installed, the value isn't there, and you didn't tag them. */
        NONE(0),
        GREEN(PkRules.GREEN),
        ORANGE(PkRules.ORANGE),
        RED(PkRules.RED);

        public final int color;

        Status(int color) {
            this.color = color;
        }

        /** Orange and red are the ones worth showing; green is everybody else. */
        public boolean flagged() {
            return this == ORANGE || this == RED;
        }

        /** Next manual tag when clicking the tag button: none, orange, red, none. */
        public Status nextTag() {
            return switch (this) {
                case NONE, GREEN -> ORANGE;
                case ORANGE -> RED;
                case RED -> NONE;
            };
        }

        public static Status parse(String s) {
            if (s == null) return NONE;
            try {
                return valueOf(s.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return NONE;
            }
        }
    }

    private PkRules() {}

    /**
     * SAO's cursor value as its renderer reads it for players (saomod 0.5.x):
     * 1 = orange, 2 and 3 = red, 0 = green. Anything else is a value we don't know, so NONE.
     */
    public static Status fromSao(int value) {
        return switch (value) {
            case 0 -> Status.GREEN;
            case 1 -> Status.ORANGE;
            case 2, 3 -> Status.RED;
            default -> Status.NONE;
        };
    }

    /**
     * How well a registry path names SAO's cursor value: 3 for "crime" and "cursor", 2 for "crime",
     * 1 for "cursor", 0 for anything else (not used). Names only, so it survives SAO's renamed classes.
     */
    public static int cursorScore(String path) {
        if (path == null) return 0;
        String p = path.toLowerCase(Locale.ROOT);
        boolean crime = p.contains("crime"), cursor = p.contains("cursor");
        if (crime && cursor) return 3;
        if (crime) return 2;
        return cursor ? 1 : 0;
    }

    /** The color to draw: SAO's live value when we have one, otherwise your own tag. */
    public static Status pick(Status live, Status manual) {
        return live != Status.NONE ? live : manual;
    }

    /** Worse of two statuses (red over orange over green over none), for grouped heads. */
    public static Status worse(Status a, Status b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
