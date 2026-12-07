package com.ultpanda.ultmap.pk;

import com.ultpanda.ultmap.UltMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads the PK gem SAO draws over a player's head. SAO keeps it as a NeoForge data attachment on the player
 * entity, which the game already has for players near you (SAO's own renderer reads it from there).
 * <p>
 * SAO renames its classes every update, so nothing here names them: the attachment is found by its registry
 * name in the "saomod" namespace (the name with "crime" / "cursor" in it). If an SAO update changes that,
 * {@link #read} returns NONE and UltMap falls back to your own tags. It is only ever asked about players the
 * game has loaded around you, never the server's player list: no radar.
 */
public final class SaoCursor {
    private static final boolean SAO = ModList.get().isLoaded("saomod");
    private static AttachmentType<?> type;
    private static boolean resolved, failed;

    private SaoCursor() {}

    /** True once the attachment has been found. */
    public static boolean available() {
        resolve();
        return type != null;
    }

    /** The gem for a loaded player, or NONE when SAO isn't there or the value can't be read. */
    public static PkRules.Status read(Player player) {
        if (failed || !available() || player == null) return PkRules.Status.NONE;
        try {
            if (!player.hasData(type)) return PkRules.Status.NONE;
            Object value = player.getData(type);
            return value instanceof Number n ? PkRules.fromSao(n.intValue()) : PkRules.Status.NONE;
        } catch (RuntimeException e) {
            failed = true; // never spam the log or break the HUD; tags still work
            UltMap.LOGGER.warn("UltMap: could not read SAO's PK cursor, using manual tags only", e);
            return PkRules.Status.NONE;
        }
    }

    private static void resolve() {
        if (resolved || !SAO) return;
        resolved = true;
        try {
            int best = 0;
            List<String> seen = new ArrayList<>();
            for (Map.Entry<ResourceKey<AttachmentType<?>>, AttachmentType<?>> e : NeoForgeRegistries.ATTACHMENT_TYPES.entrySet()) {
                var id = e.getKey().identifier();
                if (!"saomod".equals(id.getNamespace())) continue;
                seen.add(id.getPath());
                int score = PkRules.cursorScore(id.getPath());
                if (score > best) {
                    best = score;
                    type = e.getValue();
                }
            }
            if (type != null) {
                UltMap.LOGGER.info("UltMap: PK colors read from SAO attachment ({} SAO attachments seen)", seen.size());
            } else {
                UltMap.LOGGER.info("UltMap: SAO PK cursor not found, using manual tags. SAO attachments: {}", seen);
            }
        } catch (RuntimeException e) {
            failed = true;
            UltMap.LOGGER.warn("UltMap: could not look up SAO attachments, using manual tags only", e);
        }
    }
}
