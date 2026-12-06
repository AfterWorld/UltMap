package com.ultpanda.ultmap.map;

import com.ultpanda.ultmap.UltMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The top-down color of every chunk the player has loaded, saved to disk per world and dimension
 * so the big map remembers where you have been.
 *
 * Only chunks the client already has are scanned, so the map never shows anything the
 * player could not see by walking around: no hidden caves, no unloaded terrain.
 */
public final class ChunkColorCache {
    /** Color used for map areas that have never been loaded. */
    public static final int UNKNOWN = 0xFF15171C;

    private static final long RESCAN_AFTER_MS = 3000;
    private static final long SAVE_EVERY_MS = 30_000;
    /** Regions kept in memory (each 512x512 blocks). Regions on screen are never dropped, so the zoomed-out big map can exceed this. */
    private static final int MAX_REGIONS = 128;

    public static final class Entry {
        final int[] color = new int[256];     // RGB, 0 = nothing found
        final short[] height = new short[256];
        /** 0 = not water. Otherwise 1 + the number of water blocks below the surface one. */
        final byte[] waterDepth = new byte[256];
        long scannedAt;
    }

    private final Map<Long, MapRegion> regions = new HashMap<>();
    /** Chunks scanned since the last web map upload (only filled while the web map is on). */
    private final java.util.LinkedHashSet<Long> uploadQueue = new java.util.LinkedHashSet<>();
    private boolean trackUploads;
    private static final int MAX_UPLOAD_QUEUE = 20_000;
    private final MapStorage storage = new MapStorage();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private boolean caveMode;
    private BlockColors blockColors;
    private BlockAndTintGetter tintGetter;
    private int caveStartY;
    private long clock;
    private long lastSave;

    private static long key(int rx, int rz) {
        return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
    }

    private static long chunkKey(int cx, int cz) {
        return key(cx, cz);
    }

    // ------------------------------------------------------------------ web map uploads

    public void setTrackUploads(boolean on) {
        trackUploads = on;
        if (!on) uploadQueue.clear();
    }

    public int pendingUploads() {
        return uploadQueue.size();
    }

    /** Puts chunks back after a failed upload, so nothing is lost. */
    public void requeue(java.util.List<Long> keys) {
        for (Long k : keys) if (uploadQueue.size() < MAX_UPLOAD_QUEUE) uploadQueue.add(k);
    }

    /**
     * Writes up to {@code max} queued chunks in the upload format the web map server reads
     * (see webmap/lib/store.js parseUpload). Returns the chunk keys written, or an empty list.
     */
    public java.util.List<Long> writeUpload(java.io.DataOutputStream out, String dimension, int max) throws java.io.IOException {
        java.util.List<Long> taken = new java.util.ArrayList<>();
        java.util.List<Entry> entries = new java.util.ArrayList<>();
        java.util.Iterator<Long> it = uploadQueue.iterator();
        while (it.hasNext() && taken.size() < max) {
            long k = it.next();
            it.remove();
            Entry e = get((int) (k >> 32), (int) k);
            if (e == null) continue;
            taken.add(k);
            entries.add(e);
        }
        if (taken.isEmpty()) return taken;
        byte[] dim = dimension.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        out.writeBytes("UMU1");
        out.writeByte(dim.length);
        out.write(dim);
        out.writeLong(System.currentTimeMillis());
        out.writeShort(taken.size());
        for (int i = 0; i < taken.size(); i++) {
            long k = taken.get(i);
            Entry e = entries.get(i);
            out.writeInt((int) (k >> 32));
            out.writeInt((int) k);
            out.writeLong(e.scannedAt);
            for (int c : e.color) {
                out.writeByte(c >> 16);
                out.writeByte(c >> 8);
                out.writeByte(c);
            }
            for (short h : e.height) out.writeShort(h);
            out.write(e.waterDepth);
        }
        return taken;
    }

    // ------------------------------------------------------------------ lifecycle

    /** Switch to another world or dimension. Saves what we have first. */
    public void open(Path directory) {
        close();
        storage.setDirectory(directory);
        lastSave = System.currentTimeMillis();
    }

    /** Save everything and forget it (leaving a world). */
    public void close() {
        saveDirty();
        regions.clear();
        uploadQueue.clear(); // chunks belong to the world/dimension we're leaving
        storage.setDirectory(null);
    }

    /** Once per client tick: take in loaded regions, save now and then, drop old regions. */
    public void tick() {
        clock = System.currentTimeMillis();
        MapStorage.Loaded loaded;
        while ((loaded = storage.poll()) != null) merge(loaded);

        if (clock - lastSave > SAVE_EVERY_MS) {
            saveDirty();
            lastSave = clock;
        }
        if (regions.size() > MAX_REGIONS) evictOldest();
    }

    private void merge(MapStorage.Loaded loaded) {
        if (loaded.region() == null) return; // nothing saved there yet
        long k = key(loaded.rx(), loaded.rz());
        MapRegion current = regions.get(k);
        if (current == null) {
            loaded.region().lastUsed = clock;
            regions.put(k, loaded.region());
            return;
        }
        // Keep freshly scanned chunks; fill the gaps from disk.
        for (int i = 0; i < current.chunks.length; i++) {
            if (current.chunks[i] == null && loaded.region().chunks[i] != null) {
                current.chunks[i] = loaded.region().chunks[i];
            }
        }
    }

    private void saveDirty() {
        if (!storage.hasDirectory()) return;
        for (MapRegion r : regions.values()) {
            if (r.dirty) save(r);
        }
    }

    private void save(MapRegion r) {
        try {
            storage.save(r.rx, r.rz, r.serialize());
            r.dirty = false;
        } catch (IOException e) {
            UltMap.LOGGER.warn("Could not prepare map region {}, {} for saving", r.rx, r.rz, e);
        }
    }

    private void evictOldest() {
        List<MapRegion> byAge = new ArrayList<>(regions.values());
        byAge.sort(Comparator.comparingLong(r -> r.lastUsed));
        int toRemove = regions.size() - MAX_REGIONS * 3 / 4;
        for (int i = 0; i < toRemove && i < byAge.size(); i++) {
            MapRegion r = byAge.get(i);
            if (clock - r.lastUsed < 5000) break; // still on screen somewhere
            if (r.dirty) save(r);
            regions.remove(key(r.rx, r.rz));
            storage.forget(r.rx, r.rz);
        }
    }

    // ------------------------------------------------------------------ lookups

    private MapRegion region(int rx, int rz, boolean create) {
        long k = key(rx, rz);
        MapRegion r = regions.get(k);
        if (r == null) {
            storage.request(rx, rz);
            if (!create) return null;
            r = new MapRegion(rx, rz);
            regions.put(k, r);
        }
        r.lastUsed = clock;
        return r;
    }

    public Entry get(int cx, int cz) {
        MapRegion r = region(Math.floorDiv(cx, MapRegion.SIZE), Math.floorDiv(cz, MapRegion.SIZE), false);
        return r == null ? null : r.chunks[MapRegion.index(cx, cz)];
    }

    /** Y of the first air block above the ground at this column, or Integer.MIN_VALUE if unknown. */
    public int surfaceY(int wx, int wz) {
        Entry e = get(wx >> 4, wz >> 4);
        if (e == null) return Integer.MIN_VALUE;
        int idx = (wz & 15) * 16 + (wx & 15);
        return e.color[idx] == 0 ? Integer.MIN_VALUE : e.height[idx] + 1;
    }

    // ------------------------------------------------------------------ scanning

    /**
     * Scans chunks around a center, nearest first, doing at most {@code budget} chunk scans.
     * Returns true if anything changed.
     */
    public boolean refresh(ClientLevel level, int centerCx, int centerCz, int radius, int budget,
                           boolean caveMode, int caveStartY) {
        this.caveMode = caveMode;
        this.caveStartY = caveStartY;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (int r = 0; r <= radius && budget > 0; r++) {
            for (int dx = -r; dx <= r && budget > 0; dx++) {
                for (int dz = -r; dz <= r && budget > 0; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue; // ring only
                    int cx = centerCx + dx, cz = centerCz + dz;
                    Entry e = get(cx, cz);
                    if (e != null && now - e.scannedAt < RESCAN_AFTER_MS) continue;
                    ChunkAccess chunk = level.getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    MapRegion region = region(Math.floorDiv(cx, MapRegion.SIZE), Math.floorDiv(cz, MapRegion.SIZE), true);
                    int idx = MapRegion.index(cx, cz);
                    if (region.chunks[idx] == null) region.chunks[idx] = new Entry();
                    scanChunk(level, chunk, cx, cz, region.chunks[idx]);
                    region.chunks[idx].scannedAt = now;
                    region.dirty = true;
                    if (trackUploads && uploadQueue.size() < MAX_UPLOAD_QUEUE) uploadQueue.add(chunkKey(cx, cz));
                    budget--;
                    changed = true;
                }
            }
        }
        return changed;
    }

    private void scanChunk(ClientLevel level, ChunkAccess chunk, int cx, int cz, Entry e) {
        int minY = level.getMinY();
        blockColors = Minecraft.getInstance().getBlockColors();
        // Checked at runtime so a game version where the level can't give tints just uses map colors.
        Object asObject = level;
        tintGetter = asObject instanceof BlockAndTintGetter getter ? getter : null;
        int baseX = cx << 4, baseZ = cz << 4;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int x = baseX + lx, z = baseZ + lz;
                int idx = lz * 16 + lx;
                int y = caveMode ? findCaveFloor(level, x, z, minY) : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                scanColumn(level, x, y, z, minY, e, idx);
            }
        }
    }

    /** Ceiling dimensions (the Nether): show the floor the player is standing on, not the roof. */
    private int findCaveFloor(ClientLevel level, int x, int z, int minY) {
        int y = caveStartY;
        int limit = Math.max(minY, caveStartY - 48);
        while (y > limit && level.getBlockState(pos.set(x, y, z)).isAir()) y--;
        return y;
    }

    private void scanColumn(ClientLevel level, int x, int y, int z, int minY, Entry e, int idx) {
        int stop = Math.max(minY, y - 64);
        for (; y >= stop; y--) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            MapColor mc = state.getMapColor(level, pos);
            if (mc == MapColor.NONE) continue; // air, glass and other see-through blocks
            int tint = biomeTint(state);
            if (mc == MapColor.WATER) {
                int depth = 0;
                while (depth < 12 && y - depth - 1 >= minY) {
                    BlockState below = level.getBlockState(pos.set(x, y - depth - 1, z));
                    if (below.getMapColor(level, pos) != MapColor.WATER) break;
                    depth++;
                }
                pos.set(x, y, z);
                e.waterDepth[idx] = (byte) (depth + 1);
                e.color[idx] = tint >= 0 ? tint : mc.col;
            } else {
                e.waterDepth[idx] = 0;
                e.color[idx] = tint >= 0 ? Shading.tintedLand(mc.col, tint) : mc.col;
            }
            if (e.color[idx] == 0) e.color[idx] = 0x010101; // 0 means "nothing here"
            e.height[idx] = (short) y;
            return;
        }
        e.color[idx] = 0;
        e.height[idx] = (short) minY;
    }

    /**
     * The biome color the game paints this block with (grass, leaves, water, vines...), or -1 if it has none.
     * Read right after getBlockState for the same position, so {@code pos} is still that block.
     */
    private int biomeTint(BlockState state) {
        if (blockColors == null || tintGetter == null) return -1;
        try {
            BlockTintSource source = blockColors.getTintSource(state, 0);
            if (source == null) return -1;
            int c = source.colorInWorld(state, tintGetter, pos);
            return c == -1 ? -1 : c & 0xFFFFFF;
        } catch (RuntimeException ex) {
            return -1; // a modded block with a broken color handler must not break the map
        }
    }

    // ------------------------------------------------------------------ raw column data (for the smooth renderer)

    /** Map color (RGB) of the top block, or 0 if this column is unknown or empty. */
    public int baseRgb(int wx, int wz) {
        Entry e = get(wx >> 4, wz >> 4);
        return e == null ? 0 : e.color[(wz & 15) * 16 + (wx & 15)];
    }

    /** Height of the top block, or {@code fallback} if unknown. */
    public int height(int wx, int wz, int fallback) {
        return heightAt(wx, wz, fallback);
    }

    /** Raw water value: 0 = not water, otherwise 1 + water blocks below. Use {@link Shading#depthOf}. */
    public int waterDepth(int wx, int wz) {
        Entry e = get(wx >> 4, wz >> 4);
        return e == null ? 0 : e.waterDepth[(wz & 15) * 16 + (wx & 15)];
    }

    public static boolean isWater(int rgb, int depth) {
        return depth > 0 || rgb == MapColor.WATER.col;
    }

    // ------------------------------------------------------------------ colors

    /** Final ARGB color for one block column, shaded like a vanilla map (lighter on slopes facing north). */
    public int shadedColor(int wx, int wz, int step) {
        Entry e = get(wx >> 4, wz >> 4);
        if (e == null) return UNKNOWN;
        int idx = (wz & 15) * 16 + (wx & 15);
        int rgb = e.color[idx];
        if (rgb == 0) return UNKNOWN;

        float shade;
        int depth = e.waterDepth[idx];
        if (depth > 0 || rgb == MapColor.WATER.col) {
            int d = Shading.depthOf(depth);
            shade = d <= 1 ? 1.0f : d <= 4 ? 0.86f : 0.72f;
        } else {
            int h = e.height[idx];
            int hn = heightAt(wx, wz - step, h);
            shade = h > hn ? 1.0f : h == hn ? 0.86f : 0.72f;
        }
        int r = (int) (((rgb >> 16) & 0xFF) * shade);
        int g = (int) (((rgb >> 8) & 0xFF) * shade);
        int b = (int) ((rgb & 0xFF) * shade);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private int heightAt(int wx, int wz, int fallback) {
        Entry e = get(wx >> 4, wz >> 4);
        if (e == null) return fallback;
        int idx = (wz & 15) * 16 + (wx & 15);
        return e.color[idx] == 0 ? fallback : e.height[idx];
    }
}
