# UltMap web map

A private live map for your friends. Everyone running UltMap uploads what they explore, and the server merges it into one map, keeping the newest scan of each chunk. Friends open it in a browser with a private link. Waypoints and safe zones show only if their owner marks them **On web map**, and live positions only for players who turn on **Share my live position**.

- **No outside packages.** It needs Node.js 20 or newer and nothing else.
- **Built-in protection:**
  - Viewing needs the private link, which sets a cookie and removes the key from the address bar.
  - Uploading needs a per-friend token, stored only as a hash and revocable.
  - Every upload is checked: size, coordinates, names and dimension format.
  - Strict security headers, and rate limits on guesses and uploads.

## Set up on your VPS (hiyeena)

These steps put it at **map.opcdiscord.com** behind your existing Cloudflare tunnel.

### 1. Copy the folder and create the config

```bash
# on the VPS
mkdir -p ~/apps && cd ~/apps
git clone https://github.com/AfterWorld/UltMap.git
cd UltMap/webmap
node cli.js init "SAO Offline Mode" https://map.opcdiscord.com
```

`init` prints the **private link**. That's the one you share with friends, so keep it out of public channels.

### 2. Add yourself and each friend

```bash
node cli.js add-friend UltPanda
node cli.js add-friend TheirMinecraftName
```

Each command prints an **upload token once**. Send each friend their own token privately, for example in a Discord DM. It works like a password.

### 3. Start it with PM2

```bash
pm2 start ecosystem.config.cjs
pm2 save
```

It listens on **127.0.0.1:8155** only, so nothing outside the VPS can reach it directly.

### 4. Route the subdomain through your Cloudflare tunnel

In your `cloudflared` config, usually `~/.cloudflared/config.yml` or `/etc/cloudflared/config.yml`, add this **above** the final catch-all rule:

```yaml
ingress:
  - hostname: map.opcdiscord.com
    service: http://127.0.0.1:8155
  # ...your other rules...
  - service: http_status:404
```

Then create the DNS record and restart the tunnel:

```bash
cloudflared tunnel route dns <your-tunnel-name> map.opcdiscord.com
sudo systemctl restart cloudflared
```

If you route through Nginx instead, proxy `map.opcdiscord.com` to `http://127.0.0.1:8155`. Allow upload bodies up to 3 MB with `client_max_body_size 3m;`.

### 5. Open it

Open the private link from `node cli.js link`. You'll see "This map is private" until the link has been opened once on that device.

## Connect UltMap (each friend)

1. In game, while on the server, open **Y → Settings → Friends' web map...**
2. Check the map address is `https://map.opcdiscord.com`, then paste **your** upload token.
3. Click **Use this server for the web map**. UltMap only uploads while you're on this server, so singleplayer worlds never go online.
4. Turn **Web map: ON**, then click **Test connection**. It should say "Connected as YourName".
5. Optional: turn on **Share my live position** so friends see you move.
6. To show a waypoint, open it and set **Web map: ON**. For a zone, use **Web** in the Safe Zones list.

## Day-to-day commands

| Command | What it does |
|---|---|
| `node cli.js list` | Show who can upload |
| `node cli.js add-friend Name` | New friend, prints their token |
| `node cli.js remove-friend Name` | Revoke their token and hide their markers |
| `node cli.js link` | Show the private link again |
| `node cli.js new-link` | Make a new link; the old one stops working for everyone |
| `pm2 restart ultmap-web` | Apply changes to friends or the link |
| `pm2 logs ultmap-web` | See what's happening |

Map data lives in `webmap/data/`, and secrets in `webmap/config.json`. Both are kept out of git. Back up `data/` if you want to keep the map through a rebuild.

## Updating

```bash
cd ~/apps/UltMap && git pull && pm2 restart ultmap-web
```

To run the tests: `npm test` in this folder.
