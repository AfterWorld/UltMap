package com.ultpanda.ultmap.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** A GPU texture we paint map pixels into, then draw on screen with blit. */
public final class MapTexture {
    public final Identifier id;
    private DynamicTexture texture;
    private int width, height;

    public MapTexture(Identifier id) {
        this.id = id;
    }

    public int width() { return width; }
    public int height() { return height; }
    public boolean ready() { return texture != null; }

    public void ensureSize(int w, int h) {
        if (texture != null && w == width && h == height) return;
        width = w;
        height = h;
        texture = new DynamicTexture(id.toString(), w, h, false);
        // Registering under the same id replaces (and closes) the previous texture.
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }

    /** Sets one pixel. Colors are ARGB (0xAARRGGBB). */
    public void set(int x, int y, int argb) {
        texture.getPixels().fillRect(x, y, 1, 1, argb);
    }

    public void upload() {
        texture.upload();
    }
}
