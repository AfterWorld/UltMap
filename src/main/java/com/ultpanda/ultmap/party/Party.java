package com.ultpanda.ultmap.party;

import com.ultpanda.ultmap.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.List;

/**
 * Who is in your party. The SAO server's party is in-game only and isn't sent to clients in a form
 * we can read, so UltMap combines two sources:
 * <ul>
 *   <li>players you ticked in Y &gt; Party (saved per world), and</li>
 *   <li>players on your scoreboard team, if it is party-sized (many party systems color names with a team).</li>
 * </ul>
 * Only data the game already has: the tab list and the scoreboard teams the server sends.
 */
public final class Party {
    public static final int COLOR = 0xFF4CDB5A;
    public static final PartyStore MANUAL = new PartyStore();

    private Party() {}

    public static boolean isMember(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (name == null || mc.player == null || mc.level == null) return false;
        String me = mc.player.getGameProfile().name();
        if (name.equalsIgnoreCase(me)) return false;
        boolean manual = MANUAL.has(name);
        if (manual) return true;
        Settings s = Settings.get();
        if (!s.partyFromTeams) return false;
        Scoreboard board = mc.level.getScoreboard();
        PlayerTeam mine = board.getPlayersTeam(me);
        if (mine == null) return false;
        PlayerTeam theirs = board.getPlayersTeam(name);
        return PartyRules.sameParty(false, true, mine.getName(), theirs == null ? null : theirs.getName(), mine.getPlayers().size());
    }

    /** True if the player is on your party-sized team (shown as "team" in the Party tab). */
    public static boolean viaTeam(String name) {
        return !MANUAL.has(name) && isMember(name);
    }

    /** Names in the tab list, without you, sorted. */
    public static List<String> onlinePlayers() {
        Minecraft mc = Minecraft.getInstance();
        List<String> out = new ArrayList<>();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || mc.player == null) return out;
        String me = mc.player.getGameProfile().name();
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            String n = info.getProfile().name();
            if (n != null && !n.equalsIgnoreCase(me)) out.add(n);
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Party members who are online right now. */
    public static List<String> onlineMembers() {
        List<String> out = new ArrayList<>();
        for (String n : onlinePlayers()) if (isMember(n)) out.add(n);
        return out;
    }
}
