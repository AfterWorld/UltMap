'use strict';
// UltMap web map. Map coordinates: Leaflet [lat, lng] = [-blockZ, blockX]; zoom z = 2^z pixels per block.
(() => {
  const DIM_LABELS = { 'minecraft:overworld': 'Overworld', 'minecraft:the_nether': 'Nether', 'minecraft:the_end': 'End' };
  const dimDir = (d) => d.replace(/:/g, '~').replace(/\//g, '+');
  const hex = (rgb) => `#${(rgb & 0xffffff).toString(16).padStart(6, '0')}`;
  const toLatLng = (x, z) => L.latLng(-z, x);
  const el = (tag, cls, text) => {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined) e.textContent = text;
    return e;
  };

  const state = { dim: 'minecraft:overworld', selected: null, players: [], tiles: null };

  const map = L.map('map', {
    crs: L.CRS.Simple,
    minZoom: -5,
    maxZoom: 5,
    zoomSnap: 0.5,
    attributionControl: false,
    zoomControl: true,
  });

  const zonesLayer = L.layerGroup().addTo(map);
  const waypointsLayer = L.layerGroup().addTo(map);
  const playersLayer = L.layerGroup().addTo(map);

  function setTiles() {
    if (state.tiles) map.removeLayer(state.tiles);
    state.tiles = L.tileLayer(`/tiles/${encodeURIComponent(dimDir(state.dim))}/{z}/{x}/{y}.png`, {
      minNativeZoom: -4,
      maxNativeZoom: 3,
      minZoom: -5,
      maxZoom: 5,
      tileSize: 256,
      noWrap: true,
      keepBuffer: 3,
      updateWhenIdle: false,
    }).addTo(map);
    state.tiles.bringToBack();
  }

  // ---- URL hash: #dim/x/z/zoom so a view can be shared with friends
  function readHash() {
    const parts = decodeURIComponent(location.hash.slice(1)).split('/');
    if (parts.length >= 4 && /^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(parts[0])) {
      const [x, z, zoom] = parts.slice(1, 4).map(Number);
      if ([x, z, zoom].every(Number.isFinite)) return { dim: parts[0], x, z, zoom };
    }
    return null;
  }
  function writeHash() {
    const c = map.getCenter();
    const h = `#${state.dim}/${Math.round(c.lng)}/${Math.round(-c.lat)}/${map.getZoom()}`;
    history.replaceState(null, '', h);
  }

  // ---- dimension buttons
  function renderDims(dims) {
    const box = document.getElementById('dims');
    box.textContent = '';
    const list = dims.length ? dims : ['minecraft:overworld'];
    if (!list.includes(state.dim)) list.unshift(state.dim);
    for (const d of list) {
      const b = el('button', d === state.dim ? 'active' : '', DIM_LABELS[d] || d.split(':').pop());
      b.type = 'button';
      b.addEventListener('click', () => switchDim(d));
      box.appendChild(b);
    }
  }

  function switchDim(d) {
    if (d === state.dim) return;
    state.dim = d;
    setTiles();
    loadInfo();
    loadMarkers();
    loadPlayers();
    writeHash();
  }

  // ---- data
  async function getJson(url) {
    const r = await fetch(url, { credentials: 'same-origin', cache: 'no-store' });
    if (r.status === 401) {
      location.reload(); // link expired or changed: show the locked page
      throw new Error('locked');
    }
    if (!r.ok) throw new Error(`${r.status}`);
    return r.json();
  }

  async function loadInfo() {
    try {
      const info = await getJson('/api/view/info');
      document.getElementById('world').textContent = info.world;
      document.title = `${info.world} - UltMap`;
      renderDims(info.dims);
      document.getElementById('empty-note').hidden = info.dims.length > 0;
    } catch { /* retried on the next timer */ }
  }

  async function loadMarkers() {
    try {
      const m = await getJson(`/api/view/markers?d=${encodeURIComponent(state.dim)}`);
      zonesLayer.clearLayers();
      waypointsLayer.clearLayers();
      for (const z of m.zones) {
        const poly = L.polygon(z.p.map(([x, zz]) => toLatLng(x + 0.5, zz + 0.5)), {
          color: hex(z.c), weight: 2, fillOpacity: 0.22, interactive: true,
        });
        const tip = el('div', 'tip');
        tip.appendChild(el('strong', '', z.n));
        tip.appendChild(el('div', 'muted', `Safe zone · by ${z.owner}`));
        poly.bindTooltip(tip, { sticky: true });
        zonesLayer.addLayer(poly);
      }
      for (const w of m.waypoints) {
        const icon = el('div', 'wp');
        icon.style.background = hex(w.c);
        icon.textContent = initials(w.n);
        const marker = L.marker(toLatLng(w.x + 0.5, w.z + 0.5), {
          icon: L.divIcon({ html: icon, className: 'wp-wrap', iconSize: [18, 18], iconAnchor: [9, 9] }),
        });
        const tip = el('div', 'tip');
        tip.appendChild(el('strong', '', w.n));
        tip.appendChild(el('div', 'muted', `${w.x}, ${w.y}, ${w.z} · by ${w.owner}`));
        marker.bindTooltip(tip, { direction: 'top', offset: [0, -8] });
        waypointsLayer.addLayer(marker);
      }
    } catch { /* retried on the next timer */ }
  }

  function distance(blocks) {
    return blocks >= 10000 ? `${(blocks / 1000).toFixed(1)}k m` : `${Math.round(blocks)}m`;
  }

  let playersAsked = 0, playersShown = 0;

  async function loadPlayers() {
    const ask = ++playersAsked;
    const dim = state.dim;
    let players;
    try {
      players = await getJson(`/api/view/players?d=${encodeURIComponent(state.dim)}`);
    } catch {
      return;
    }
    // Polls run every second; a slow answer must never replace a newer one (or another dimension's).
    if (ask < playersShown || dim !== state.dim) return;
    playersShown = ask;
    state.players = players;
    playersLayer.clearLayers();
    const list = document.getElementById('players');
    list.textContent = '';
    for (const p of state.players) {
      const dot = el('div', 'player');
      dot.style.background = colorFor(p.name);
      dot.textContent = initials(p.name);
      const arrow = el('div', 'facing');
      arrow.style.transform = `rotate(${p.yaw + 180}deg)`;
      dot.appendChild(arrow);
      const marker = L.marker(toLatLng(p.x, p.z), {
        icon: L.divIcon({ html: dot, className: 'player-wrap', iconSize: [22, 22], iconAnchor: [11, 11] }),
        zIndexOffset: 1000,
      });
      marker.bindTooltip(el('span', '', p.name), { permanent: state.selected === p.name, direction: 'top', offset: [0, -12] });
      marker.on('click', () => select(p.name));
      playersLayer.addLayer(marker);

      const li = el('li', state.selected === p.name ? 'active' : '');
      const sw = el('span', 'swatch');
      sw.style.background = colorFor(p.name);
      li.appendChild(sw);
      li.appendChild(el('span', '', p.name));
      // With someone selected, everyone else shows how far they are from them.
      const sel = state.selected && state.selected !== p.name && state.players.find((q) => q.name === state.selected);
      const where = `${Math.round(p.x)}, ${Math.round(p.y)}, ${Math.round(p.z)}`;
      li.appendChild(el('span', 'muted right', sel ? `${where} · ${distance(Math.hypot(p.x - sel.x, p.z - sel.z))}` : where));
      li.addEventListener('click', () => select(p.name));
      list.appendChild(li);
    }
    document.getElementById('player-count').textContent = state.players.length ? String(state.players.length) : '';
    document.getElementById('no-players').style.display = state.players.length ? 'none' : '';
    if (document.getElementById('follow').checked && state.selected) {
      const p = state.players.find((q) => q.name === state.selected);
      if (p) map.panTo(toLatLng(p.x, p.z), { animate: true });
    }
  }

  function select(name) {
    state.selected = state.selected === name ? null : name;
    const p = state.players.find((q) => q.name === name);
    if (p && state.selected) map.setView(toLatLng(p.x, p.z), Math.max(map.getZoom(), 1));
    loadPlayers();
  }

  function initials(name) {
    const words = String(name).trim().split(/\s+/);
    const s = words.length > 1 ? words[0][0] + words[1][0] : String(name).slice(0, 2);
    return s.toUpperCase();
  }

  function colorFor(name) {
    let h = 0;
    for (const ch of name) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
    return `hsl(${h % 360} 65% 50%)`;
  }

  // ---- controls
  map.on('mousemove', (e) => {
    const x = Math.floor(e.latlng.lng), z = Math.floor(-e.latlng.lat);
    document.getElementById('coords').textContent = `X ${x}   Z ${z}`;
  });
  map.on('moveend zoomend', writeHash);
  document.getElementById('show-zones').addEventListener('change', (e) => (e.target.checked ? zonesLayer.addTo(map) : map.removeLayer(zonesLayer)));
  document.getElementById('show-waypoints').addEventListener('change', (e) => (e.target.checked ? waypointsLayer.addTo(map) : map.removeLayer(waypointsLayer)));
  document.getElementById('panel-toggle').addEventListener('click', () => document.body.classList.toggle('panel-hidden'));

  // ---- start
  const start = readHash();
  if (start) state.dim = start.dim;
  setTiles();
  map.setView(start ? toLatLng(start.x, start.z) : toLatLng(0, 0), start ? start.zoom : 0);
  loadInfo();
  loadMarkers();
  loadPlayers();
  setInterval(loadPlayers, 1000); // positions arrive every second
  setInterval(loadMarkers, 15000);
  setInterval(() => {
    loadInfo();
    if (state.tiles) state.tiles.redraw(); // new exploration appears without a reload
  }, 60000);
})();
