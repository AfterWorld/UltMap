'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const zlib = require('node:zlib');
const { Config } = require('../lib/config');
const { createServer } = require('../server');
const { parseUpload, COLS } = require('../lib/store');

/** Builds an upload exactly like the mod's Java writer (big-endian DataOutputStream). */
function makeUpload(dim, chunks, clientNow = Date.now()) {
  const parts = [];
  const head = Buffer.alloc(4 + 1);
  head.write('UMU1', 0, 'ascii');
  head[4] = Buffer.byteLength(dim);
  parts.push(head, Buffer.from(dim));
  const now = Buffer.alloc(10);
  now.writeBigInt64BE(BigInt(clientNow), 0);
  now.writeUInt16BE(chunks.length, 8);
  parts.push(now);
  for (const c of chunks) {
    const b = Buffer.alloc(16 + COLS * 6);
    let o = 0;
    b.writeInt32BE(c.cx, o); o += 4;
    b.writeInt32BE(c.cz, o); o += 4;
    b.writeBigInt64BE(BigInt(c.scannedAt ?? clientNow), o); o += 8;
    for (let k = 0; k < COLS; k++) { const rgb = c.rgb ?? 0x7fb238; b[o++] = rgb >> 16; b[o++] = (rgb >> 8) & 255; b[o++] = rgb & 255; }
    for (let k = 0; k < COLS; k++) { b.writeInt16BE(c.height ?? 64 + (k % 16), o); o += 2; }
    for (let k = 0; k < COLS; k++) b[o++] = c.water ?? 0;
    parts.push(b);
  }
  return zlib.gzipSync(Buffer.concat(parts));
}

async function setup() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'ultmap-web-'));
  const file = path.join(dir, 'config.json');
  Config.create(file, { worldName: 'Test World', publicUrl: 'https://map.example.com' });
  const config = new Config(file);
  const adam = config.addFriend('UltPanda');
  const sam = config.addFriend('Sam_01');
  const server = createServer(config, { log: () => {} });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const req = (p, opts = {}) => fetch(base + p, { redirect: 'manual', ...opts });
  const res = await req(`/?key=${config.viewerKey}`);
  const cookie = res.headers.get('set-cookie').split(';')[0];
  return { dir, config, server, base, req, adam, sam, cookie, viewRes: res };
}

test('web map server end to end', async (t) => {
  const s = await setup();
  t.after(() => s.server.close());
  const view = (p) => s.req(p, { headers: { cookie: s.cookie } });
  const post = (p, token, body, type = 'application/json') =>
    s.req(p, { method: 'POST', headers: { authorization: `Bearer ${token}`, 'content-type': type }, body });

  await t.test('private link sets a secure, http-only cookie and strips the key', () => {
    assert.strictEqual(s.viewRes.status, 302);
    assert.strictEqual(s.viewRes.headers.get('location'), '/');
    const sc = s.viewRes.headers.get('set-cookie');
    assert.match(sc, /HttpOnly/);
    assert.match(sc, /Secure/);
    assert.doesNotMatch(sc, new RegExp(s.config.viewerKey));
  });

  await t.test('without the link: locked page, no tiles, no data', async () => {
    assert.strictEqual((await s.req('/')).status, 401);
    assert.strictEqual((await s.req('/api/view/info')).status, 401);
    assert.strictEqual((await s.req('/tiles/minecraft~overworld/0/0/0.png')).status, 401);
    assert.strictEqual((await s.req('/?key=wrong')).status, 401);
  });

  await t.test('security headers are set', async () => {
    const r = await view('/');
    assert.strictEqual(r.status, 200);
    assert.match(r.headers.get('content-security-policy'), /script-src 'self'/);
    assert.strictEqual(r.headers.get('referrer-policy'), 'no-referrer');
    assert.strictEqual(r.headers.get('x-frame-options'), 'DENY');
  });

  await t.test('uploads need a valid token', async () => {
    const body = makeUpload('minecraft:overworld', [{ cx: 0, cz: 0 }]);
    assert.strictEqual((await post('/api/upload', 'umt_nope', body)).status, 401);
    const ok = await post('/api/upload', s.adam, body);
    assert.strictEqual(ok.status, 200);
    assert.deepStrictEqual(await ok.json(), { accepted: 1, skipped: 0 });
  });

  await t.test('merging keeps the newest scan per chunk', async () => {
    const now = Date.now();
    // Sam's scan is older than Adam's: skipped. Then a newer one replaces it.
    const older = makeUpload('minecraft:overworld', [{ cx: 0, cz: 0, rgb: 0xff0000, scannedAt: now - 60_000 }], now);
    assert.deepStrictEqual(await (await post('/api/upload', s.sam, older)).json(), { accepted: 0, skipped: 1 });
    const newer = makeUpload('minecraft:overworld', [{ cx: 0, cz: 0, rgb: 0x0000ff, scannedAt: now + 5 }], now + 5);
    assert.deepStrictEqual(await (await post('/api/upload', s.sam, newer)).json(), { accepted: 1, skipped: 0 });
    assert.strictEqual(s.server.store.column('minecraft:overworld', 3, 3).rgb, 0x0000ff);
  });

  await t.test('a wrong client clock cannot make old data win', async () => {
    const now = Date.now();
    // Client clock set a year ahead: its "fresh" scan is converted to server time, not trusted as-is.
    const skewed = makeUpload('minecraft:overworld', [{ cx: 5, cz: 5, scannedAt: now + 3.15e10 }], now + 3.15e10);
    await post('/api/upload', s.sam, skewed);
    const scanned = s.server.store.region('minecraft:overworld', 0, 0, false).scanned[5 * 32 + 5];
    assert.ok(scanned <= Date.now() + 1000);
  });

  await t.test('tiles render from uploaded chunks, cache with ETag, and validate paths', async () => {
    const r = await view('/tiles/minecraft~overworld/1/0/0.png');
    assert.strictEqual(r.status, 200);
    assert.strictEqual(r.headers.get('content-type'), 'image/png');
    const png = Buffer.from(await r.arrayBuffer());
    assert.ok(png.length > 200, 'tile has content');
    const again = await s.req('/tiles/minecraft~overworld/1/0/0.png', { headers: { cookie: s.cookie, 'if-none-match': r.headers.get('etag') } });
    assert.strictEqual(again.status, 304);
    for (const bad of ['/tiles/..~..%2Fetc/0/0/0.png', '/tiles/minecraft~overworld/99/0/0.png', '/tiles/minecraft~overworld/0/x/0.png']) {
      assert.strictEqual((await view(bad)).status, 400, bad);
    }
  });

  await t.test('positions show under the token owner, never a claimed name', async () => {
    const r = await post('/api/position', s.adam, JSON.stringify({ d: 'minecraft:overworld', x: 10, y: 70, z: -5, yaw: 90, name: 'Notch' }));
    assert.strictEqual(r.status, 200);
    const players = await (await view('/api/view/players?d=minecraft:overworld')).json();
    assert.deepStrictEqual(players.map((p) => p.name), ['UltPanda']);
    await post('/api/position', s.adam, JSON.stringify({ share: false }));
    assert.strictEqual((await (await view('/api/view/players')).json()).length, 0);
  });

  await t.test('markers are validated and cleaned', async () => {
    const body = {
      waypoints: [
        { n: '<img src=x onerror=alert(1)>§cBase', d: 'minecraft:overworld', x: 1, y: 64, z: 2, c: 123 },
        { n: 'far', d: 'minecraft:overworld', x: 1e12, y: 0, z: 0, c: 0 },
        { n: 'bad', d: '../../etc', x: 1, y: 1, z: 1, c: 0 },
      ],
      zones: [{ n: 'Spawn', d: 'minecraft:overworld', c: 0x4cdb5a, p: [[0, 0], [10, 0], [10, 10]] }, { n: 'tiny', d: 'minecraft:overworld', c: 0, p: [[0, 0]] }],
    };
    const r = await post('/api/markers', s.adam, JSON.stringify(body));
    assert.deepStrictEqual(await r.json(), { waypoints: 1, zones: 1 });
    const m = await (await view('/api/view/markers?d=minecraft:overworld')).json();
    assert.strictEqual(m.waypoints[0].n, '<img src=x onerror=alert(1)>Base'); // stored as text; the page never renders it as HTML
    assert.strictEqual(m.waypoints[0].c, 0x4cdb5a, 'unknown colors snap to the palette');
    assert.strictEqual(m.waypoints[0].owner, 'UltPanda');
  });

  await t.test('oversized and malformed uploads are rejected', async () => {
    assert.strictEqual((await post('/api/upload', s.adam, Buffer.alloc(3 * 1024 * 1024))).status, 413);
    assert.strictEqual((await post('/api/upload', s.adam, zlib.gzipSync(Buffer.from('hello')))).status, 400);
    const bomb = zlib.gzipSync(Buffer.alloc(50 * 1024 * 1024));
    assert.strictEqual((await post('/api/upload', s.adam, bomb)).status, 400);
    assert.strictEqual((await post('/api/markers', s.adam, '{not json')).status, 400);
    const badDim = makeUpload('../evil', [{ cx: 0, cz: 0 }]);
    assert.strictEqual((await post('/api/upload', s.adam, badDim)).status, 400);
  });

  await t.test('token guessing gets rate limited', async () => {
    let limited = false;
    for (let i = 0; i < 20; i++) {
      if ((await s.req('/api/ping', { headers: { authorization: 'Bearer guess' + i } })).status === 429) limited = true;
    }
    assert.ok(limited);
  });

  await t.test('data survives a restart', async () => {
    s.server.store.flush();
    const config = new Config(s.config.file);
    const again = createServer(config, { log: () => {} });
    assert.strictEqual(again.store.column('minecraft:overworld', 3, 3).rgb, 0x0000ff);
    again.close();
  });

  await t.test('removed friends can no longer upload', async () => {
    s.config.removeFriend('Sam_01');
    const r = await post('/api/upload', s.sam, makeUpload('minecraft:overworld', [{ cx: 1, cz: 1 }]));
    assert.ok([401, 429].includes(r.status), `got ${r.status}`); // 429 once guessing has been rate limited
  });
});

test('parseUpload rejects out-of-range values', () => {
  const ok = makeUpload('minecraft:overworld', [{ cx: 1, cz: -1 }]);
  assert.strictEqual(parseUpload(ok).chunks.length, 1);
  assert.throws(() => parseUpload(makeUpload('minecraft:overworld', [{ cx: 3_000_000, cz: 0 }])), /out of range/);
  assert.throws(() => parseUpload(makeUpload('minecraft:overworld', [{ cx: 0, cz: 0, height: 9999 }])), /height/);
  assert.throws(() => parseUpload(makeUpload('minecraft:overworld', [{ cx: 0, cz: 0, water: 200 }])), /water/);
});
