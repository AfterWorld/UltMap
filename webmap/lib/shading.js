'use strict';
// Same look as the mod's Shading.java: hill shading from the north-west, soft block edges,
// water by depth. Kept in step with the Java version so the web map matches the minimap.

const L = (() => {
  const x = -1, y = 1.6, z = -1, len = Math.hypot(x, y, z);
  return { x: x / len, y: y / len, z: z / len };
})();
const FLAT = L.y;

function hillShade(west, east, north, south, step) {
  const dx = (east - west) / (2 * step);
  const dz = (south - north) / (2 * step);
  const nx = -dx, ny = 1, nz = -dz;
  const len = Math.hypot(nx, ny, nz);
  const dot = (nx * L.x + ny * L.y + nz * L.z) / len;
  return Math.max(0.55, Math.min(1.3, 1 + (dot - FLAT) * 1.5));
}

const clamp255 = (v) => (v < 0 ? 0 : v > 255 ? 255 : v | 0);

function applyShade(rgb, shade) {
  return (clamp255(((rgb >> 16) & 255) * shade) << 16) | (clamp255(((rgb >> 8) & 255) * shade) << 8) | clamp255((rgb & 255) * shade);
}

function mix(a, b, t) {
  const r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
  const g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
  const bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
  return (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(bl);
}

const DEFAULT_WATER = 0x3f76e4, PALETTE_WATER = 0x4040ff;
const depthOf = (raw) => Math.max(0, raw - 1);

function water(rgb, raw) {
  const base = rgb === PALETTE_WATER || rgb === 0 ? DEFAULT_WATER : rgb;
  const t = Math.min(depthOf(raw), 12) / 12;
  return mix(mix(base, 0xffffff, 0.12), applyShade(base, 0.42), Math.pow(t, 0.8));
}

const isWater = (rgb, raw) => raw > 0 || rgb === PALETTE_WATER;

function soften(t, sharpness) {
  const v = (t - 0.5) * sharpness + 0.5;
  return v < 0 ? 0 : v > 1 ? 1 : v;
}

function bilinear(c00, c10, c01, c11, fx, fz) {
  const ch = (s) => {
    const a = (c00 >> s) & 255, b = (c10 >> s) & 255, c = (c01 >> s) & 255, d = (c11 >> s) & 255;
    const top = a + (b - a) * fx, bottom = c + (d - c) * fx;
    return clamp255(Math.round(top + (bottom - top) * fz));
  };
  return (ch(16) << 16) | (ch(8) << 8) | ch(0);
}

module.exports = { hillShade, applyShade, mix, water, isWater, depthOf, soften, bilinear };
