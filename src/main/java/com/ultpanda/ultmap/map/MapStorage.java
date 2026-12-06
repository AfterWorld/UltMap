package com.ultpanda.ultmap.map;

import com.ultpanda.ultmap.UltMap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Reads and writes map regions on a background thread so the game never stutters on disk access.
 * Files: &lt;game dir&gt;/ultmap/maps/&lt;world&gt;/&lt;dimension&gt;/r.&lt;x&gt;.&lt;z&gt;.bin
 */
final class MapStorage {
    record Loaded(int generation, int rx, int rz, MapRegion region) {}

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "UltMap IO");
        t.setDaemon(true);
        return t;
    });

    static {
        // Let queued saves finish when the game closes.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            IO.shutdown();
            try {
                IO.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }, "UltMap IO shutdown"));
    }

    private final ConcurrentLinkedQueue<Loaded> done = new ConcurrentLinkedQueue<>();
    private final Set<Long> requested = new HashSet<>(); // game thread only
    private Path dir;
    private int generation;

    private static long key(int rx, int rz) {
        return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
    }

    void setDirectory(Path newDir) {
        dir = newDir;
        generation++; // results still in flight for the old world are ignored
        requested.clear();
    }

    boolean hasDirectory() {
        return dir != null;
    }

    /** Asks for a region to be loaded from disk once. The result arrives through {@link #poll()}. */
    void request(int rx, int rz) {
        if (dir == null || !requested.add(key(rx, rz))) return;
        Path file = file(rx, rz);
        int gen = generation;
        IO.execute(() -> {
            MapRegion region = null;
            try {
                if (Files.exists(file)) region = MapRegion.deserialize(rx, rz, Files.readAllBytes(file));
            } catch (Exception e) {
                UltMap.LOGGER.warn("Could not read map region {}", file, e);
            }
            done.add(new Loaded(gen, rx, rz, region));
        });
    }

    /** Forget that a region was loaded, so it is read again next time (after it was dropped from memory). */
    void forget(int rx, int rz) {
        requested.remove(key(rx, rz));
    }

    void save(int rx, int rz, byte[] data) {
        if (dir == null) return;
        Path file = file(rx, rz);
        IO.execute(() -> {
            try {
                Files.createDirectories(file.getParent());
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.write(tmp, data);
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                UltMap.LOGGER.warn("Could not save map region {}", file, e);
            }
        });
    }

    /** Next finished load for the current world, or null. */
    Loaded poll() {
        Loaded l;
        while ((l = done.poll()) != null) {
            if (l.generation() == generation) return l;
        }
        return null;
    }

    private Path file(int rx, int rz) {
        return dir.resolve("r." + rx + "." + rz + ".bin");
    }
}
