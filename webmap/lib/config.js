'use strict';
// config.json: settings, the private viewer key, and friends' upload tokens (stored only as hashes).
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

const NAME_RE = /^[A-Za-z0-9_]{1,16}$/;

function hash(token) {
  return crypto.createHash('sha256').update(String(token)).digest('hex');
}

function randomToken(bytes = 24) {
  return crypto.randomBytes(bytes).toString('base64url');
}

/** Constant-time compare of two hex/base64 strings. */
function safeEqual(a, b) {
  const x = Buffer.from(String(a)), y = Buffer.from(String(b));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

class Config {
  constructor(file) {
    this.file = file;
    const raw = JSON.parse(fs.readFileSync(file, 'utf8'));
    this.port = raw.port ?? 8155;
    this.host = raw.host ?? '127.0.0.1';
    this.worldName = raw.worldName ?? 'Minecraft';
    this.publicUrl = raw.publicUrl ?? '';
    this.viewerKey = raw.viewerKey;
    this.trustProxy = raw.trustProxy ?? true;
    this.friends = Array.isArray(raw.friends) ? raw.friends : [];
    this.dataDir = path.resolve(path.dirname(file), raw.dataDir ?? 'data');
    if (!this.viewerKey) throw new Error('config.json has no viewerKey. Run: node cli.js init');
  }

  static create(file, { worldName, publicUrl }) {
    const cfg = {
      port: 8155,
      host: '127.0.0.1',
      worldName: worldName || 'Minecraft',
      publicUrl: publicUrl || '',
      viewerKey: randomToken(),
      trustProxy: true,
      dataDir: 'data',
      friends: [],
    };
    fs.writeFileSync(file, JSON.stringify(cfg, null, 2), { mode: 0o600 });
  }

  save() {
    const out = {
      port: this.port, host: this.host, worldName: this.worldName, publicUrl: this.publicUrl,
      viewerKey: this.viewerKey, trustProxy: this.trustProxy,
      dataDir: path.relative(path.dirname(this.file), this.dataDir) || 'data', friends: this.friends,
    };
    const tmp = `${this.file}.tmp`;
    fs.writeFileSync(tmp, JSON.stringify(out, null, 2), { mode: 0o600 });
    fs.renameSync(tmp, this.file);
  }

  /** The cookie stores a hash of the key, so the link key itself never sits in the browser's cookies. */
  viewerCookieValue() {
    return hash(`viewer:${this.viewerKey}`);
  }

  friendForToken(token) {
    if (!token) return null;
    const h = hash(token);
    return this.friends.find((f) => safeEqual(f.tokenHash, h)) || null;
  }

  addFriend(name) {
    if (!NAME_RE.test(name)) throw new Error('Use their Minecraft name: letters, numbers and _ only, up to 16 characters.');
    if (this.friends.some((f) => f.name.toLowerCase() === name.toLowerCase())) throw new Error(`${name} is already a friend. Remove them first to make a new token.`);
    const token = `umt_${randomToken()}`;
    this.friends.push({ name, tokenHash: hash(token), created: new Date().toISOString() });
    this.save();
    return token;
  }

  removeFriend(name) {
    const before = this.friends.length;
    this.friends = this.friends.filter((f) => f.name.toLowerCase() !== name.toLowerCase());
    if (this.friends.length === before) throw new Error(`No friend named ${name}.`);
    this.save();
  }

  rotateViewerKey() {
    this.viewerKey = randomToken();
    this.save();
  }

  viewerLink() {
    const base = (this.publicUrl || `http://localhost:${this.port}`).replace(/\/$/, '');
    return `${base}/?key=${this.viewerKey}`;
  }
}

module.exports = { Config, hash, randomToken, safeEqual, NAME_RE };
