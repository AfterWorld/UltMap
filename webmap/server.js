'use strict';
// UltMap web map server: a private, merged, live map of what you and your friends explored.
// Run behind your Cloudflare tunnel. No external packages.
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const { URL } = require('node:url');
const { Config, safeEqual } = require('./lib/config');
const { Store, parseUpload } = require('./lib/store');
const { renderTile, tileBounds, MIN_ZOOM, MAX_ZOOM } = require('./lib/render');
const { Markers, validate } = require('./lib/markers');
const { RateLimiter } = require('./lib/ratelimit');
const { encodePng } = require('./lib/png');

const PUBLIC = path.join(__dirname, 'public');
const COOKIE = 'um_view';
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png' };
const EMPTY_TILE = encodePng(1, 1, new Uint8Array(4));
const MAX_TILE_CACHE = 4000;

function createServer(config, { log = console.log } = {}) {
  const store = new Store(config.dataDir);
  const markers = new Markers(config.dataDir);
  const tileCache = new Map(); // "dim|z|x|y" -> {stamp, png}
  const viewerLimit = new RateLimiter(600, 20);   // per IP: tiles load in bursts
  const uploadLimit = new RateLimiter(20, 0.5);    // per friend
  const positionLimit = new RateLimiter(10, 2);    // the mod sends one a second; room for network jitter
  const markerLimit = new RateLimiter(10, 0.2);
  const authFailLimit = new RateLimiter(10, 0.1);  // slows down token guessing

  // Static files are an explicit list, so no request can reach anything else on disk.
  const staticFiles = new Map();
  (function scan(dir, prefix) {
    for (const f of fs.readdirSync(dir, { withFileTypes: true })) {
      if (f.isDirectory()) scan(path.join(dir, f.name), `${prefix}${f.name}/`);
      else if (TYPES[path.extname(f.name)] && f.name !== 'index.html' && f.name !== 'locked.html') staticFiles.set(`/${prefix}${f.name}`, path.join(dir, f.name));
    }
  })(PUBLIC, '');

  const secure = config.publicUrl.startsWith('https://');

  function clientIp(req) {
    const remote = req.socket.remoteAddress || '';
    const local = remote === '127.0.0.1' || remote === '::1' || remote === '::ffff:127.0.0.1';
    if (config.trustProxy && local) {
      const cf = req.headers['cf-connecting-ip'];
      if (typeof cf === 'string' && cf.length < 64) return cf;
      const xff = req.headers['x-forwarded-for'];
      if (typeof xff === 'string') return xff.split(',')[0].trim().slice(0, 64);
    }
    return remote;
  }

  function send(res, status, body, type = 'application/json; charset=utf-8', extra = {}) {
    const data = typeof body === 'string' || Buffer.isBuffer(body) ? body : JSON.stringify(body);
    res.writeHead(status, {
      'Content-Type': type,
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
      'X-Frame-Options': 'DENY',
      'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
      ...extra,
    });
    res.end(data);
  }

  function cookies(req) {
    const out = {};
    for (const part of String(req.headers.cookie || '').split(';')) {
      const i = part.indexOf('=');
      if (i > 0) out[part.slice(0, i).trim()] = part.slice(i + 1).trim();
    }
    return out;
  }

  const isViewer = (req) => safeEqual(cookies(req)[COOKIE] || '', config.viewerCookieValue());

  function friendFor(req, res, ip) {
    const auth = String(req.headers.authorization || '');
    const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
    const friend = config.friendForToken(token);
    if (!friend) {
      if (!authFailLimit.allow(ip)) send(res, 429, { error: 'too many attempts, wait a bit' });
      else send(res, 401, { error: 'unknown upload token' });
      return null;
    }
    return friend;
  }

  function readBody(req, limit) {
    return new Promise((resolve, reject) => {
      const tooLarge = () => Object.assign(new Error('request too large'), { status: 413 });
      if (Number(req.headers['content-length']) > limit) return reject(tooLarge());
      const parts = [];
      let size = 0;
      req.on('data', (c) => {
        size += c.length;
        if (size > limit) {
          req.removeAllListeners('data');
          req.pause();
          reject(tooLarge());
          return;
        }
        parts.push(c);
      });
      req.on('end', () => resolve(Buffer.concat(parts)));
      req.on('error', reject);
    });
  }

  async function readJson(req, limit) {
    const buf = await readBody(req, limit);
    try {
      return JSON.parse(buf.toString('utf8'));
    } catch {
      throw Object.assign(new Error('invalid JSON'), { status: 400 });
    }
  }

  function tile(req, res, parts) {
    // /tiles/<dim dir>/<z>/<x>/<y>.png
    const dim = Store.dimFromDir(decodeURIComponent(parts[2] || ''));
    const z = Number(parts[3]), x = Number(parts[4]), y = Number(String(parts[5] || '').replace(/\.png$/, ''));
    if (!dim || ![z, x, y].every(Number.isInteger) || z < MIN_ZOOM || z > MAX_ZOOM || Math.abs(x) > 1e6 || Math.abs(y) > 1e6) {
      return send(res, 400, { error: 'bad tile' });
    }
    const b = tileBounds(z, x, y);
    const stamp = store.stamp(dim, b.x0 - 4, b.z0 - 4, b.x0 + b.span + 4, b.z0 + b.span + 4);
    const etag = `"${z}.${stamp.length > 200 ? require('node:crypto').createHash('sha1').update(stamp).digest('hex') : stamp}"`;
    if (req.headers['if-none-match'] === etag) return send(res, 304, '', 'image/png', { ETag: etag });
    const key = `${dim}|${z}|${x}|${y}`;
    let hit = tileCache.get(key);
    if (!hit || hit.stamp !== stamp) {
      const png = renderTile(store, dim, z, x, y) || EMPTY_TILE;
      hit = { stamp, png };
      tileCache.delete(key);
      tileCache.set(key, hit);
      if (tileCache.size > MAX_TILE_CACHE) tileCache.delete(tileCache.keys().next().value);
    }
    send(res, 200, hit.png, 'image/png', { ETag: etag, 'Cache-Control': 'private, no-cache' });
  }

  async function handle(req, res) {
    const ip = clientIp(req);
    const url = new URL(req.url, 'http://local');
    const p = url.pathname;

    // ---- pages and assets
    if (req.method === 'GET' && p === '/') {
      const key = url.searchParams.get('key');
      if (key !== null) {
        if (!authFailLimit.allow(`view:${ip}`)) return send(res, 429, 'Too many attempts. Wait a few minutes.', 'text/plain');
        if (safeEqual(key, config.viewerKey)) {
          const flags = `Path=/; HttpOnly; SameSite=Lax; Max-Age=${60 * 60 * 24 * 60}${secure ? '; Secure' : ''}`;
          // Redirect so the key leaves the address bar (and the browser history).
          return send(res, 302, '', 'text/plain', { 'Set-Cookie': `${COOKIE}=${config.viewerCookieValue()}; ${flags}`, Location: '/' });
        }
      }
      const page = isViewer(req) ? 'index.html' : 'locked.html';
      return send(res, isViewer(req) ? 200 : 401, fs.readFileSync(path.join(PUBLIC, page)), TYPES['.html'], { 'Cache-Control': 'no-store' });
    }
    if (req.method === 'GET' && p === '/favicon.ico') return send(res, 204, '', 'image/x-icon', { 'Cache-Control': 'public, max-age=86400' });
    if (req.method === 'GET' && staticFiles.has(p)) {
      return send(res, 200, fs.readFileSync(staticFiles.get(p)), TYPES[path.extname(p)], { 'Cache-Control': 'public, max-age=3600' });
    }

    // ---- viewer API (needs the private link cookie)
    if (req.method === 'GET' && (p.startsWith('/tiles/') || p.startsWith('/api/view/'))) {
      if (!isViewer(req)) return send(res, 401, { error: 'open the private link first' });
      if (!viewerLimit.allow(ip)) return send(res, 429, { error: 'slow down' });
      if (p.startsWith('/tiles/')) return tile(req, res, p.split('/'));
      const dim = url.searchParams.get('d');
      if (dim !== null && !Store.validDim(dim)) return send(res, 400, { error: 'bad dimension' });
      if (p === '/api/view/info') return send(res, 200, { world: config.worldName, dims: [...store.dims].sort() });
      if (p === '/api/view/players') return send(res, 200, markers.players(dim));
      if (p === '/api/view/markers') return send(res, 200, markers.all(dim));
      return send(res, 404, { error: 'not found' });
    }

    // ---- friend API (needs an upload token)
    if (p.startsWith('/api/')) {
      const friend = friendFor(req, res, ip);
      if (!friend) {
        log(`Refused ${req.method} ${p}: unknown upload token`);
        return;
      }
      if (req.method === 'GET' && p === '/api/ping') return send(res, 200, { ok: true, name: friend.name, world: config.worldName });
      if (req.method === 'POST' && p === '/api/upload') {
        if (!uploadLimit.allow(friend.name)) return send(res, 429, { error: 'uploading too often' });
        const body = await readBody(req, 2 * 1024 * 1024);
        let parsed;
        try {
          parsed = parseUpload(body);
        } catch (e) {
          log(`Rejected upload from ${friend.name}: ${e.message}`);
          return send(res, 400, { error: e.message });
        }
        let accepted = 0, empty = 0;
        for (const c of parsed.chunks) {
          if (c.rgb.every((v) => v === 0)) empty++;
          if (store.putChunk(parsed.dim, c.cx, c.cz, c.scannedAt, c.rgb, c.height, c.water)) accepted++;
        }
        log(`${friend.name}: ${accepted}/${parsed.chunks.length} chunks in ${parsed.dim}${empty ? ` (${empty} had no visible ground)` : ''}`);
        return send(res, 200, { accepted, skipped: parsed.chunks.length - accepted });
      }
      if (req.method === 'POST' && p === '/api/position') {
        if (!positionLimit.allow(friend.name)) return send(res, 429, { error: 'too often' });
        const body = await readJson(req, 4096);
        if (body && body.share === false) {
          markers.clearPosition(friend.name);
          return send(res, 200, { ok: true });
        }
        try {
          markers.setPosition(friend.name, body); // shown under the token's name, never a name the client claims
        } catch (e) {
          return send(res, 400, { error: e.message });
        }
        return send(res, 200, { ok: true });
      }
      if (req.method === 'POST' && p === '/api/markers') {
        if (!markerLimit.allow(friend.name)) return send(res, 429, { error: 'too often' });
        const body = await readJson(req, 512 * 1024);
        let clean;
        try {
          clean = validate(body);
        } catch (e) {
          return send(res, 400, { error: e.message });
        }
        markers.set(friend.name, clean);
        return send(res, 200, { waypoints: clean.waypoints.length, zones: clean.zones.length });
      }
      return send(res, 404, { error: 'not found' });
    }
    send(res, 404, 'Not found', 'text/plain');
  }

  const server = http.createServer((req, res) => {
    req.setTimeout(30_000);
    handle(req, res).catch((e) => {
      if (!res.headersSent) {
        // After a refused upload, close the connection instead of reading the rest of it.
        const extra = e.status === 413 ? { Connection: 'close' } : {};
        send(res, e.status || 500, { error: e.status ? e.message : 'server error' }, undefined, extra);
        if (e.status === 413) res.on('finish', () => req.socket.destroy());
      }
      if (!e.status) log(`Error on ${req.method} ${req.url}: ${e.stack || e}`);
    });
  });

  const flusher = setInterval(() => {
    try {
      store.flush();
    } catch (e) {
      log(`Could not save map data: ${e.message}`);
    }
  }, 30_000);
  server.on('close', () => {
    clearInterval(flusher);
    store.flush();
  });
  server.store = store;
  server.markers = markers;
  return server;
}

module.exports = { createServer };

if (require.main === module) {
  const config = new Config(path.join(__dirname, 'config.json'));
  const server = createServer(config);
  server.listen(config.port, config.host, () => {
    console.log(`UltMap web map for "${config.worldName}" on http://${config.host}:${config.port}`);
    console.log(`${config.friends.length} friend(s) can upload. Private link: node cli.js link`);
  });
  const stop = () => {
    server.close(() => process.exit(0));
    server.closeAllConnections();
  };
  process.on('SIGINT', stop);
  process.on('SIGTERM', stop);
}
