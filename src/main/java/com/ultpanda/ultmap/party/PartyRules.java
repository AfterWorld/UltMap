package com.ultpanda.ultmap.party;

/** Pure rules for who counts as party (kept free of game classes so they can be tested on their own). */
public final class PartyRules {
    /** SAO parties hold at most 8 players. A bigger team is a server-wide name color, not a party. */
    public static final int MAX_PARTY_TEAM = 8;

    /** Colors for a party member's health: healthy, hurt, low. */
    public static final int HEALTHY = 0xFF4CDB5A, HURT = 0xFFFFD54F, LOW = 0xFFFF5252;
    /** Health must climb this far above the alert level before the same player can alert again. */
    public static final double REARM_MARGIN = 0.15;

    private PartyRules() {}

    /** Health as 0..1. Unknown or broken values count as full, so they never raise a false alarm. */
    public static double healthRatio(float health, float maxHealth) {
        if (!(maxHealth > 0) || Float.isNaN(health)) return 1;
        return Math.max(0, Math.min(1, health / maxHealth));
    }

    /** Green above 60%, yellow down to 30%, red below. */
    public static int healthColor(double ratio) {
        if (ratio >= 0.6) return HEALTHY;
        if (ratio >= 0.3) return HURT;
        return LOW;
    }

    /** True when {@code ratio} is at or below the alert level ({@code percent} 0 = alerts off). */
    public static boolean isLow(double ratio, int percent) {
        return percent > 0 && ratio > 0 && ratio * 100 <= percent;
    }

    /** True once health is far enough above the alert level to warn again next time it drops. */
    public static boolean recovered(double ratio, int percent) {
        return ratio * 100 >= percent + REARM_MARGIN * 100;
    }

    /**
     * @param myTeam      name of my scoreboard team, or null
     * @param theirTeam   name of their scoreboard team, or null
     * @param teamSize    how many players are on my team
     */
    public static boolean sameParty(boolean manual, boolean useTeams, String myTeam, String theirTeam, int teamSize) {
        if (manual) return true;
        return useTeams && myTeam != null && myTeam.equals(theirTeam) && teamSize >= 2 && teamSize <= MAX_PARTY_TEAM;
    }
}
