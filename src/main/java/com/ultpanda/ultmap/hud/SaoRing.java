package com.ultpanda.ultmap.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * The SAO style's thin glowing ring around the round minimap. The ring is painted once into a white
 * texture with soft alpha, then drawn tinted (light cyan, or the safe zone's color while you're in one).
 */
public final class SaoRing {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("ultmap", "sao_ring");
    /** Texture size, and the ring's radius inside it; the rest is room for the glow. */
    private static final int TEX = 256;
    private static final double RING_R = 104;
    private static boolean ready;

    private SaoRing() {}

    /** Alpha (0..1) of the ring texture at distance {@code d} texels from the center. Pure, for tests. */
    static double alphaAt(double d) {
        double off = d - RING_R;
        double core = Math.max(0, 1 - Math.abs(off) / 2.2);        // thin bright line
        double glow = Math.exp(-(off * off) / (off > 0 ? 70.0 : 40.0)) * 0.55; // soft halo, a bit wider outside
        double inner = off < 0 && off > -16 ? 0.12 * (1 + off / 16) : 0; // faint inner sheen
        return Math.min(1, core + glow + inner);
    }

    private static void ensure() {
        if (ready) return;
        DynamicTexture tex = new DynamicTexture(ID.toString(), TEX, TEX, false);
        double c = TEX / 2.0;
        for (int y = 0; y < TEX; y++) {
            for (int x = 0; x < TEX; x++) {
                double d = Math.hypot(x + 0.5 - c, y + 0.5 - c);
                int a = (int) Math.round(alphaAt(d) * 255);
                tex.getPixels().fillRect(x, y, 1, 1, (a << 24) | 0xFFFFFF);
            }
        }
        tex.upload();
        Minecraft.getInstance().getTextureManager().register(ID, tex);
        ready = true;
    }

    /** Draws the ring around a round map whose top-left is (x, y) and which is {@code size} GUI pixels wide. */
    public static void draw(GuiGraphicsExtractor g, int x, int y, int size, int argb) {
        ensure();
        double scale = (size / 2.0) / RING_R;
        int drawn = (int) Math.round(TEX * scale);
        int left = x + size / 2 - drawn / 2, top = y + size / 2 - drawn / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, ID, left, top, 0f, 0f, drawn, drawn, TEX, TEX, TEX, TEX, argb);
    }
}
