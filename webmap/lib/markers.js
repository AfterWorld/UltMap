'use strict';
// Waypoints and zones friends chose to show on the web map, plus live positions (opt-in).
// Everything arriving here is untrusted and validated with the same limits as the mod's share codes.
const fs = require('node:fs');
const path = require('node:path');
const { Store } = require('./store');

const MAX_ITEMS = 300, MAX_POINTS = 256, MAX_NAME = 32, COORD = 30_000_000;
const PALETTE = [0x4cdb5a, 0x42a5f5, 0xffe24a, 0xb65cff, 0xff5252, 0xf2f2f2, 0xff9a3c, 0x3ce6e6];
const POSITION_TTL_MS = 15_000;

function cleanName(raw, fallback) {
  if (typeof raw !== 'string') return fallback;
  // Strip Minecraft formatting codes and control characters; HTML is escaped again in the browser.
  const s = raw.replace(/§./g, '').replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, MAX_NAME);
  return s || fallback;
}

const int = (v, limit) => (Number.isInteger(v) && Math.abs(v) <= limit ? v : null);
const color = (c) => (PALETTE.includes(c) ? c : PALETTE[0]);

function validate(body) {
  if (!body || typeof body !== 'object') throw new Error('expected an object');
  const w = Array.isArray(body.waypoints) ? body.waypoints : [];
  const z = Array.isArray(body.zones) ? body.zones : [];
  if (w.length + z.length > MAX_ITEMS) throw new Error('too many markers');
  const waypoints = [];
  for (const it of w) {
    if (!it || !Store.validDim(it.d)) continue;
    const x = int(it.x, COORD), y = int(it.y, 4096), zz = int(it.z, COORD);
    if (x === null || y === null || zz === null) continue;
    waypoints.push({ n: cleanName(it.n, 'Waypoint'), d: it.d, x, y, z: zz, c: color(it.c) });
  }
  const zones = [];
  for (const it of z) {
    if (!it || !Store.validDim(it.d) || !Array.isArray(it.p) || it.p.length < 3 || it.p.length > MAX_POINTS) continue;
    const p = [];
    for (const pt of it.p) {
      if (!Array.isArray(pt) || pt.length !== 2) { p.length = 0; break; }
      const x = int(pt[0], COORD), zz = int(pt[1], COORD);
      if (x === null || zz === null) { p.length = 0; break; }
      p.push([x, zz]);
    }
    if (p.length >= 3) zones.push({ n: cleanName(it.n, 'Safe Zone'), d: it.d, c: color(it.c), p });
  }
  return { waypoints, zones };
}

class Markers {
  constructor(dataDir) {
    this.file = path.join(dataDir, 'markers.json');
    this.byFriend = {};
    try {
      this.byFriend = JSON.parse(fs.readFileSync(this.file, 'utf8'));
    } catch {
      this.byFriend = {};
    }
    this.positions = new Map(); // friend name -> {d,x,y,z,yaw,t}
  }

  set(friend, markers) {
    this.byFriend[friend] = { ...markers, updated: Date.now() };
    const tmp = `${this.file}.tmp`;
    fs.writeFileSync(tmp, JSON.stringify(this.byFriend));
    fs.renameSync(tmp, this.file);
  }

  forget(friend) {
    delete this.byFriend[friend];
    this.positions.delete(friend);
    fs.writeFileSync(this.file, JSON.stringify(this.byFriend));
  }

  all(dim) {
    const waypoints = [], zones = [];
    for (const [owner, m] of Object.entries(this.byFriend)) {
      for (const w of m.waypoints || []) if (!dim || w.d === dim) waypoints.push({ ...w, owner });
      for (const z of m.zones || []) if (!dim || z.d === dim) zones.push({ ...z, owner });
    }
    return { waypoints, zones };
  }

  setPosition(friend, body) {
    if (!body || !Store.validDim(body.d)) throw new Error('bad dimension');
    const num = (v, lim) => (typeof v === 'number' && Number.isFinite(v) && Math.abs(v) <= lim ? v : null);
    const x = num(body.x, COORD), y = num(body.y, 4096), z = num(body.z, COORD), yaw = num(body.yaw, 100000) ?? 0;
    if (x === null || y === null || z === null) throw new Error('bad position');
    this.positions.set(friend, { d: body.d, x, y, z, yaw, t: Date.now() });
  }

  clearPosition(friend) {
    this.positions.delete(friend);
  }

  players(dim) {
    const now = Date.now(), out = [];
    for (const [name, p] of this.positions) {
      if (now - p.t > POSITION_TTL_MS) { this.positions.delete(name); continue; }
      if (!dim || p.d === dim) out.push({ name, ...p, age: now - p.t });
    }
    return out;
  }
}

module.exports = { Markers, validate, cleanName, PALETTE };
