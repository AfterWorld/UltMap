'use strict';
// Merged map data from every friend's uploads, kept as 32x32-chunk regions on disk.
// For each chunk the newest scan wins, so the map stays current as people explore.
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const REGION = 32;
const COLS = 256; // block columns per chunk
const DIM_RE = /^[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}$/;
const DISK_MAGIC = 0x554d5331; // "UMS1"
const MAX_CACHED_REGIONS = 96; // about 1.8 MB each in memory

class Region {
  constructor(rx, rz) {
    this.rx = rx;
    this.rz = rz;
    this.present = new Uint8Array(REGION * REGION);
    this.scanned = new Float64Array(REGION * REGION);
    this.rgb = new Uint32Array(REGION * REGION * COLS);
    this.height = new Int16Array(REGION * REGION * COLS);
    this.water = new Uint8Array(REGION * REGION * COLS);
    // Starts from the clock so a region reloaded from disk never reuses an old version number.
    this.version = Date.now() * 1000;
    this.dirty = false;
    this.lastUsed = Date.now();
  }

  serialize() {
    let count = 0;
    for (let i = 0; i < this.present.length; i++) if (this.present[i]) count++;
    const per = 2 + 8 + COLS * 3 + COLS * 2 + COLS;
    const buf = Buffer.alloc(6 + count * per);
    buf.writeUInt32BE(DISK_MAGIC, 0);
    buf.writeUInt16BE(count, 4);
    let o = 6;
    for (let i = 0; i < this.present.length; i++) {
      if (!this.present[i]) continue;
      buf.writeUInt16BE(i, o); o += 2;
      buf.writeDoubleBE(this.scanned[i], o); o += 8;
      const base = i * COLS;
      for (let k = 0; k < COLS; k++) {
        const c = this.rgb[base + k];
        buf[o++] = (c >> 16) & 255; buf[o++] = (c >> 8) & 255; buf[o++] = c & 255;
      }
      for (let k = 0; k < COLS; k++) { buf.writeInt16BE(this.height[base + k], o); o += 2; }
      for (let k = 0; k < COLS; k++) buf[o++] = this.water[base + k];
    }
    return zlib.gzipSync(buf);
  }

  static deserialize(rx, rz, gz) {
    const buf = zlib.gunzipSync(gz, { maxOutputLength: 4 * 1024 * 1024 });
    if (buf.readUInt32BE(0) !== DISK_MAGIC) throw new Error('not a region file');
    const r = new Region(rx, rz);
    const count = buf.readUInt16BE(4);
    let o = 6;
    for (let n = 0; n < count; n++) {
      const i = buf.readUInt16BE(o); o += 2;
      if (i >= REGION * REGION) throw new Error('bad chunk index');
      r.present[i] = 1;
      r.scanned[i] = buf.readDoubleBE(o); o += 8;
      const base = i * COLS;
      for (let k = 0; k < COLS; k++) { r.rgb[base + k] = (buf[o] << 16) | (buf[o + 1] << 8) | buf[o + 2]; o += 3; }
      for (let k = 0; k < COLS; k++) { r.height[base + k] = buf.readInt16BE(o); o += 2; }
      for (let k = 0; k < COLS; k++) r.water[base + k] = buf[o++];
    }
    return r;
  }
}

const floorDiv = (a, b) => Math.floor(a / b);
const mod = (a, b) => ((a % b) + b) % b;

class Store {
  constructor(dataDir) {
    this.dataDir = dataDir;
    this.regions = new Map(); // key "dim|rx|rz" -> Region
    this.dims = new Set();
    fs.mkdirSync(path.join(dataDir, 'regions'), { recursive: true });
    for (const d of fs.readdirSync(path.join(dataDir, 'regions'))) {
      const dim = Store.dimFromDir(d);
      if (dim) this.dims.add(dim);
    }
  }

  static validDim(dim) {
    return typeof dim === 'string' && DIM_RE.test(dim) && !dim.includes('..');
  }

  // Folder names never contain path separators: "minecraft:the_nether" -> "minecraft~the_nether".
  static dimDir(dim) {
    return dim.replace(/:/g, '~').replace(/\//g, '+');
  }

  static dimFromDir(d) {
    const dim = d.replace(/~/g, ':').replace(/\+/g, '/');
    return Store.validDim(dim) ? dim : null;
  }

  file(dim, rx, rz) {
    return path.join(this.dataDir, 'regions', Store.dimDir(dim), `r.${rx}.${rz}.bin`);
  }

  /** Region for reading or writing; loaded from disk or created empty. */
  region(dim, rx, rz, create) {
    const key = `${dim}|${rx}|${rz}`;
    let r = this.regions.get(key);
    if (!r) {
      const file = this.file(dim, rx, rz);
      if (fs.existsSync(file)) {
        try {
          r = Region.deserialize(rx, rz, fs.readFileSync(file));
        } catch (e) {
          console.warn(`Skipping damaged region ${file}: ${e.message}`);
        }
      }
      if (!r && !create) return null;
      if (!r) r = new Region(rx, rz);
      this.regions.set(key, r);
      this.evict();
    }
    r.lastUsed = Date.now();
    return r;
  }

  evict() {
    if (this.regions.size <= MAX_CACHED_REGIONS) return;
    const byAge = [...this.regions.entries()].sort((a, b) => a[1].lastUsed - b[1].lastUsed);
    for (const [key, r] of byAge.slice(0, this.regions.size - MAX_CACHED_REGIONS * 0.75)) {
      if (r.dirty) this.saveRegion(key, r);
      this.regions.delete(key);
    }
  }

  /** Stores one uploaded chunk unless we already have a newer scan of it. Returns true if it was used. */
  putChunk(dim, cx, cz, scannedAt, rgb, height, water) {
    const r = this.region(dim, floorDiv(cx, REGION), floorDiv(cz, REGION), true);
    const i = mod(cz, REGION) * REGION + mod(cx, REGION);
    if (r.present[i] && r.scanned[i] >= scannedAt) return false;
    r.present[i] = 1;
    r.scanned[i] = scannedAt;
    r.rgb.set(rgb, i * COLS);
    r.height.set(height, i * COLS);
    r.water.set(water, i * COLS);
    r.version++;
    r.dirty = true;
    this.dims.add(dim);
    return true;
  }

  /** Column data for the renderer, or null if nobody has explored it. */
  column(dim, wx, wz) {
    const cx = floorDiv(wx, 16), cz = floorDiv(wz, 16);
    const r = this.region(dim, floorDiv(cx, REGION), floorDiv(cz, REGION), false);
    if (!r) return null;
    const i = mod(cz, REGION) * REGION + mod(cx, REGION);
    if (!r.present[i]) return null;
    const k = i * COLS + mod(wz, 16) * 16 + mod(wx, 16);
    const rgb = r.rgb[k];
    return rgb === 0 ? null : { rgb, height: r.height[k], water: r.water[k] };
  }

  /** A stamp that changes whenever any region in the block rectangle changes (for tile caching). */
  stamp(dim, x0, z0, x1, z1) {
    const rx0 = floorDiv(floorDiv(x0, 16), REGION), rx1 = floorDiv(floorDiv(x1, 16), REGION);
    const rz0 = floorDiv(floorDiv(z0, 16), REGION), rz1 = floorDiv(floorDiv(z1, 16), REGION);
    const parts = [];
    for (let rz = rz0; rz <= rz1; rz++) {
      for (let rx = rx0; rx <= rx1; rx++) {
        const r = this.region(dim, rx, rz, false);
        parts.push(r ? r.version : '-');
      }
    }
    return parts.join('.');
  }

  saveRegion(key, r) {
    const [dim] = key.split('|');
    const file = this.file(dim, r.rx, r.rz);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    const tmp = `${file}.tmp`;
    fs.writeFileSync(tmp, r.serialize());
    fs.renameSync(tmp, file);
    r.dirty = false;
  }

  flush() {
    for (const [key, r] of this.regions) if (r.dirty) this.saveRegion(key, r);
  }
}

// ---------------------------------------------------------------- upload format

const UPLOAD_MAGIC = 'UMU1';
const MAX_CHUNKS_PER_UPLOAD = 1024;
const CHUNK_BYTES = 4 + 4 + 8 + COLS * 3 + COLS * 2 + COLS;
const COORD_LIMIT = 30_000_000;
const MAX_AGE_MS = 30 * 24 * 3600 * 1000;

/**
 * Parses a gzipped upload from the mod. Untrusted input: every size and value is checked.
 * Scan times are converted to server time using the client's clock, so friends' clocks don't matter.
 */
function parseUpload(gz, now = Date.now()) {
  const maxRaw = 64 + MAX_CHUNKS_PER_UPLOAD * CHUNK_BYTES;
  let buf;
  try {
    buf = zlib.gunzipSync(gz, { maxOutputLength: maxRaw });
  } catch (e) {
    throw new Error('upload is not valid gzip or is too large');
  }
  if (buf.length < 15 || buf.toString('ascii', 0, 4) !== UPLOAD_MAGIC) throw new Error('not an UltMap upload');
  let o = 4;
  const dimLen = buf[o++];
  if (o + dimLen > buf.length) throw new Error('truncated');
  const dim = buf.toString('utf8', o, o + dimLen); o += dimLen;
  if (!Store.validDim(dim)) throw new Error('bad dimension');
  if (o + 10 > buf.length) throw new Error('truncated');
  const clientNow = Number(buf.readBigInt64BE(o)); o += 8;
  const count = buf.readUInt16BE(o); o += 2;
  if (count > MAX_CHUNKS_PER_UPLOAD) throw new Error('too many chunks');
  if (buf.length !== o + count * CHUNK_BYTES) throw new Error('wrong length');

  const chunks = [];
  for (let n = 0; n < count; n++) {
    const cx = buf.readInt32BE(o); o += 4;
    const cz = buf.readInt32BE(o); o += 4;
    const scannedAt = Number(buf.readBigInt64BE(o)); o += 8;
    if (Math.abs(cx * 16) > COORD_LIMIT || Math.abs(cz * 16) > COORD_LIMIT) throw new Error('chunk out of range');
    const rgb = new Uint32Array(COLS), height = new Int16Array(COLS), water = new Uint8Array(COLS);
    for (let k = 0; k < COLS; k++) { rgb[k] = (buf[o] << 16) | (buf[o + 1] << 8) | buf[o + 2]; o += 3; }
    for (let k = 0; k < COLS; k++) {
      const h = buf.readInt16BE(o); o += 2;
      if (h < -2048 || h > 4096) throw new Error('height out of range');
      height[k] = h;
    }
    for (let k = 0; k < COLS; k++) {
      const w = buf[o++];
      if (w > 13) throw new Error('water depth out of range');
      water[k] = w;
    }
    const age = Math.min(MAX_AGE_MS, Math.max(0, clientNow - scannedAt));
    chunks.push({ cx, cz, scannedAt: now - age, rgb, height, water });
  }
  return { dim, chunks };
}

module.exports = { Store, Region, parseUpload, REGION, COLS, CHUNK_BYTES, UPLOAD_MAGIC, MAX_CHUNKS_PER_UPLOAD };
