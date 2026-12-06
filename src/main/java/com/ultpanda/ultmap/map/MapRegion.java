package com.ultpanda.ultmap.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** 32 x 32 chunks of map data, the unit that is saved to and loaded from disk. */
final class MapRegion {
    static final int SIZE = 32;
    private static final int MAGIC = 0x554D5231; // "UMR1"

    final int rx, rz;
    final ChunkColorCache.Entry[] chunks = new ChunkColorCache.Entry[SIZE * SIZE];
    boolean dirty;
    long lastUsed;

    MapRegion(int rx, int rz) {
        this.rx = rx;
        this.rz = rz;
    }

    static int index(int cx, int cz) {
        return (Math.floorMod(cz, SIZE) * SIZE) + Math.floorMod(cx, SIZE);
    }

    /** Copies the data into a compressed byte array. Runs on the game thread, so it must be quick. */
    byte[] serialize() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            int count = 0;
            for (ChunkColorCache.Entry e : chunks) if (e != null) count++;
            out.writeInt(MAGIC);
            out.writeShort(count);
            for (int i = 0; i < chunks.length; i++) {
                ChunkColorCache.Entry e = chunks[i];
                if (e == null) continue;
                out.writeShort(i);
                for (int c : e.color) {
                    out.writeByte(c >> 16);
                    out.writeByte(c >> 8);
                    out.writeByte(c);
                }
                for (short h : e.height) out.writeShort(h);
                out.write(e.waterDepth);
            }
        }
        return bytes.toByteArray();
    }

    static MapRegion deserialize(int rx, int rz, byte[] data) throws IOException {
        MapRegion region = new MapRegion(rx, rz);
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data)))) {
            if (in.readInt() != MAGIC) throw new IOException("Not an UltMap region file");
            int count = in.readUnsignedShort();
            for (int n = 0; n < count; n++) {
                int i = in.readUnsignedShort();
                if (i >= region.chunks.length) throw new IOException("Bad chunk index " + i);
                ChunkColorCache.Entry e = new ChunkColorCache.Entry();
                for (int k = 0; k < 256; k++) {
                    e.color[k] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
                }
                for (int k = 0; k < 256; k++) e.height[k] = in.readShort();
                in.readFully(e.waterDepth);
                // scannedAt stays 0, so the chunk is rescanned as soon as the player is near it again.
                region.chunks[i] = e;
            }
        }
        return region;
    }
}
