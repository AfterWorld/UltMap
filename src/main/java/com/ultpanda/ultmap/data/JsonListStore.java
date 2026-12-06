package com.ultpanda.ultmap.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.ultpanda.ultmap.UltMap;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * A list of things (zones, waypoints) saved as readable JSON, one file per world:
 * config/ultmap/&lt;folder&gt;/&lt;world&gt;.json
 */
public class JsonListStore<T> {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final String folder;
    private final Type listType;
    private final Predicate<T> valid;
    protected final List<T> items = new ArrayList<>();
    private String worldKey;

    public JsonListStore(String folder, Type listType, Predicate<T> valid) {
        this.folder = folder;
        this.listType = listType;
        this.valid = valid;
    }

    public List<T> all() {
        return Collections.unmodifiableList(items);
    }

    public boolean isLoaded() {
        return worldKey != null;
    }

    public void add(T item) {
        items.add(item);
        save();
    }

    /** Adds without saving, for temporary items the load filter drops anyway (e.g. rally points). */
    public void addTemporary(T item) {
        items.add(item);
    }

    /** Removes without saving. */
    public void removeTemporary(T item) {
        items.remove(item);
    }

    public void remove(T item) {
        items.remove(item);
        save();
    }

    public void load(String key) {
        if (key.equals(worldKey)) return;
        worldKey = key;
        items.clear();
        Path file = file();
        try {
            if (Files.exists(file)) {
                List<T> loaded = GSON.fromJson(Files.readString(file), listType);
                if (loaded != null) {
                    for (T t : loaded) if (t != null && valid.test(t)) items.add(t);
                }
            }
        } catch (Exception e) {
            UltMap.LOGGER.warn("Could not read {}", file, e);
        }
    }

    public void unload() {
        worldKey = null;
        items.clear();
    }

    public void save() {
        if (worldKey == null) return;
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(items));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            UltMap.LOGGER.warn("Could not save {}", file, e);
        }
    }

    private Path file() {
        return FMLPaths.CONFIGDIR.get().resolve(UltMap.MODID).resolve(folder).resolve(worldKey + ".json");
    }
}
