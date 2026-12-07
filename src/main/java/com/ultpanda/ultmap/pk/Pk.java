package com.ultpanda.ultmap.pk;

import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.party.Party;
import net.minecraft.client.player.AbstractClientPlayer;

/**
 * PK colors for players the game has loaded near you: SAO's gem when it can be read, otherwise the
 * orange / red tag you gave them in Y &gt; Party &amp; SAO. Party members keep their party color.
 */
public final class Pk {
    public static final PkStore TAGS = new PkStore();

    private Pk() {}

    public static PkRules.Status status(AbstractClientPlayer player) {
        if (player == null || !Settings.get().pkColors) return PkRules.Status.NONE;
        return PkRules.pick(SaoCursor.read(player), TAGS.get(player.getGameProfile().name()));
    }

    /** Orange or red ARGB for a flagged, non-party player; 0 otherwise. */
    public static int color(AbstractClientPlayer player) {
        if (player == null || Party.colorOf(player) != 0) return 0;
        PkRules.Status s = status(player);
        return s.flagged() ? s.color : 0;
    }

    /** Worst PK color in a group of overlapping heads; 0 if nobody is flagged. */
    public static int groupColor(Iterable<? extends AbstractClientPlayer> players) {
        PkRules.Status worst = PkRules.Status.NONE;
        for (AbstractClientPlayer p : players) {
            if (Party.colorOf(p) != 0) continue;
            PkRules.Status s = status(p);
            if (s.flagged()) worst = PkRules.worse(worst, s);
        }
        return worst.flagged() ? worst.color : 0;
    }

    /** Border / dot color for a group: party first, then PK, then 0 (the caller's default). */
    public static int markColor(Iterable<? extends AbstractClientPlayer> players) {
        int party = Party.groupColor(players);
        return party != 0 ? party : groupColor(players);
    }
}
