package com.ultpanda.ultmap.data;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/** A file-safe name for the world the player is in: the singleplayer save folder or the server address. */
public final class WorldKeys {
    private WorldKeys() {}

    public static String current() {
        Minecraft mc = Minecraft.getInstance();
        String raw = "unknown";
        IntegratedServer sp = mc.getSingleplayerServer();
        if (sp != null) {
            Path root = sp.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path name = root.getFileName();
            raw = "world_" + (name != null ? name.toString() : "singleplayer");
        } else if (mc.getConnection() != null) {
            ServerData data = mc.getConnection().getServerData();
            if (data != null && data.ip != null) raw = "server_" + data.ip;
        }
        return safe(raw);
    }

    public static String safe(String raw) {
        return raw.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
