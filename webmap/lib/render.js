'use strict';
// Renders 256x256 map tiles from the merged store, in the same style as the mod.
// Zoom z: 2^z pixels per block. z >= 1 blends blocks smoothly; z <= 0 samples blocks directly.
const S = require('./shading');
const { encodePng } = require('./png');

const TILE = 256;
const MIN_ZOOM = -4, MAX_ZOOM = 3;
const PAD = 3;
const EDGE_SHARPNESS = 1.0;

function blocksPerPixel(z) {
  return Math.pow(2, -z);
}

/** Block rectangle a tile covers, with a small border for slope shading. */
function tileBounds(z, tx, ty) {
  const bpp = blocksPerPixel(z);
  const x0 = tx * TILE * bpp, z0 = ty * TILE * bpp, span = TILE * bpp;
  return { bpp, x0, z0, span };
}

function renderTile(store, dim, z, tx, ty) {
  const { bpp, x0, z0 } = tileBounds(z, tx, ty);
  const out = new Uint8Array(TILE * TILE * 4);
  let anything = false;

  if (bpp < 1) {
    anything = renderSmooth(store, dim, bpp, x0, z0, out);
  } else {
    const step = Math.max(1, Math.round(bpp));
    for (let py = 0; py < TILE; py++) {
      const wz = Math.floor(z0 + (py + 0.5) * bpp);
      for (let px = 0; px < TILE; px++) {
        const wx = Math.floor(x0 + (px + 0.5) * bpp);
        const c = store.column(dim, wx, wz);
        if (!c) continue;
        let rgb;
        if (S.isWater(c.rgb, c.water)) {
          rgb = S.water(c.rgb, c.water);
        } else {
          const h = (x, zz) => { const n = store.column(dim, x, zz); return n && !S.isWater(n.rgb, n.water) ? n.height : c.height; };
          rgb = S.applyShade(c.rgb, S.hillShade(h(wx - step, wz), h(wx + step, wz), h(wx, wz - step), h(wx, wz + step), step));
        }
        put(out, px, py, rgb, 255);
        anything = true;
      }
    }
  }
  return anything ? encodePng(TILE, TILE, out) : null;
}

function put(out, px, py, rgb, a) {
  const i = (py * TILE + px) * 4;
  out[i] = (rgb >> 16) & 255;
  out[i + 1] = (rgb >> 8) & 255;
  out[i + 2] = rgb & 255;
  out[i + 3] = a;
}

/** Zoomed in: shaded block colors on a grid, blended between block centers. */
function renderSmooth(store, dim, bpp, x0, z0, out) {
  const bx0 = Math.floor(x0) - 1, bz0 = Math.floor(z0) - 1;
  const gw = Math.floor(x0 + TILE * bpp) + 2 - bx0, gh = Math.floor(z0 + TILE * bpp) + 2 - bz0;
  const hw = gw + 2 * PAD, hh = gh + 2 * PAD;
  const base = new Int32Array(hw * hh), heights = new Float32Array(hw * hh), water = new Uint8Array(hw * hh);
  let anything = false;
  for (let j = 0; j < hh; j++) {
    for (let i = 0; i < hw; i++) {
      const c = store.column(dim, bx0 - PAD + i, bz0 - PAD + j);
      const k = j * hw + i;
      if (c) {
        base[k] = c.rgb;
        heights[k] = c.height;
        water[k] = c.water;
        anything = true;
      } else {
        base[k] = -1;
        heights[k] = NaN;
      }
    }
  }
  if (!anything) return false;
  const smooth = blur(heights, hw, hh);

  // Shaded colors per block; alpha 0 where unexplored so the page background shows through.
  const grid = new Int32Array(gw * gh), alpha = new Uint8Array(gw * gh);
  for (let j = 0; j < gh; j++) {
    for (let i = 0; i < gw; i++) {
      const k = (j + PAD) * hw + (i + PAD);
      const rgb = base[k];
      if (rgb < 0) continue;
      alpha[j * gw + i] = 255;
      grid[j * gw + i] = S.isWater(rgb, water[k])
        ? S.water(rgb, water[k])
        : S.applyShade(rgb, S.hillShade(smooth[k - 2], smooth[k + 2], smooth[k - 2 * hw], smooth[k + 2 * hw], 2));
    }
  }

  const sharp = Math.min(EDGE_SHARPNESS, 1 / bpp);
  for (let py = 0; py < TILE; py++) {
    const gz = z0 + (py + 0.5) * bpp - 0.5 - bz0;
    const iz = Math.floor(gz), fz = S.soften(gz - iz, sharp);
    for (let px = 0; px < TILE; px++) {
      const gx = x0 + (px + 0.5) * bpp - 0.5 - bx0;
      const ix = Math.floor(gx), fx = S.soften(gx - ix, sharp);
      const i00 = iz * gw + ix;
      const a = alpha[i00] * (1 - fx) * (1 - fz) + alpha[i00 + 1] * fx * (1 - fz)
        + alpha[i00 + gw] * (1 - fx) * fz + alpha[i00 + gw + 1] * fx * fz;
      if (a < 1) continue;
      // Unexplored neighbors borrow the nearest explored color so edges fade instead of darkening.
      const pick = (idx) => (alpha[idx] ? grid[idx] : grid[i00] || grid[i00 + 1] || grid[i00 + gw] || grid[i00 + gw + 1]);
      const rgb = S.bilinear(pick(i00), pick(i00 + 1), pick(i00 + gw), pick(i00 + gw + 1), fx, fz);
      put(out, px, py, rgb, Math.round(a));
    }
  }
  return true;
}

/** 5x5 binomial blur that ignores unexplored columns. */
function blur(h, w, hh) {
  const k = [1, 4, 6, 4, 1];
  const tmp = new Float32Array(w * hh), out = new Float32Array(w * hh);
  for (let j = 0; j < hh; j++) {
    for (let i = 0; i < w; i++) {
      let sum = 0, wt = 0;
      for (let d = -2; d <= 2; d++) {
        const ii = i + d;
        if (ii < 0 || ii >= w) continue;
        const v = h[j * w + ii];
        if (Number.isNaN(v)) continue;
        sum += v * k[d + 2]; wt += k[d + 2];
      }
      tmp[j * w + i] = wt ? sum / wt : NaN;
    }
  }
  for (let j = 0; j < hh; j++) {
    for (let i = 0; i < w; i++) {
      let sum = 0, wt = 0;
      for (let d = -2; d <= 2; d++) {
        const jj = j + d;
        if (jj < 0 || jj >= hh) continue;
        const v = tmp[jj * w + i];
        if (Number.isNaN(v)) continue;
        sum += v * k[d + 2]; wt += k[d + 2];
      }
      out[j * w + i] = wt ? sum / wt : 64;
    }
  }
  return out;
}

module.exports = { renderTile, tileBounds, TILE, MIN_ZOOM, MAX_ZOOM };
