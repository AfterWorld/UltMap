package com.ultpanda.ultmap.party;

/** Pure rules for who counts as party (kept free of game classes so they can be tested on their own). */
public final class PartyRules {
    /** SAO parties hold at most 8 players. A bigger team is a server-wide name color, not a party. */
    public static final int MAX_PARTY_TEAM = 8;

    private PartyRules() {}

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
