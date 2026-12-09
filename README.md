# UltMap

A simple minimap for Minecraft **26.2** on **NeoForge**, with safe zones you outline on the map, waypoints and player heads.

UltMap runs only on your own game. Everything you add (zones and waypoints) is a personal marker that only you can see.

## Keys

| Key | What it does |
|---|---|
| **Y** | Open the UltMap menu: Map, Safe Zones, Waypoints, Settings. It reopens on the tab you used last. |
| **Z** | Change the minimap zoom (512, 256, 128, 64 or 32 blocks across) |
| **B** | Add a waypoint where you're standing |
| (not set) | Show or hide the minimap |

You can change all of these in **Options > Controls > Key Binds > UltMap**.

## Features

**Minimap**
- **Real biome colors.** Grass, leaves and water use the same biome tint as in the world, so swamps look murky and jungles bright.
- **Smooth terrain.** The map is painted at your screen's real resolution, with soft blending between blocks, hill shading that makes slopes read as real landforms, and water shaded by depth.
- **Round or square**, with north always up. You can **drag it anywhere on screen**: Y → Settings → **Move / resize minimap**.
- **Quality** setting: High, Balanced or Performance. Balanced is the default. Repaints also slow down automatically on slower PCs, so the map never costs noticeable frame rate.
- Your arrow, plus the heads of other players nearby. Heads that would overlap are grouped, and each group is labeled with its players' names (up to three, then "and N more"). Labels never cover each other.
- Players farther away than the minimap shows are pinned to its edge in their direction (smaller head, light border), so you see them as soon as the game loads them. Labels can show each player's distance ("Steve 42m"); set **Player labels** in Settings.
- **Nearby alert:** a popup (and a bell, if **Alert sounds** is on) when another player comes within 50 blocks. Change the distance (25, 50, 100, 200 or OFF) in Settings. UltMap can only see players the server has sent to your game, so on servers with a short player tracking range a player may appear closer than you expect.
- Waypoint icons. Waypoints that are off the map stick to its edge, so you always know which way they are.
- Arrows on the edge pointing to safe zones that are off the map, with how far away they are.
- Coordinates, biome name and the name of the safe zone you're in.

**Map tab (Y)**
- Drag to move around and scroll to zoom.
- The map is saved to disk, so it remembers everywhere you've explored, even after you log out.
- **Right-click** anywhere to add a waypoint there. **Click** a waypoint to edit it.
- **Search** box in the top bar: type a waypoint or zone name, then click a result (or press Enter) to jump to it.
- **Scale bar** in the top right, and a **Grid** button that shows chunk lines (region lines when zoomed far out).
- Press **C** (or click the coordinates in the bottom right) to copy the coordinates under your mouse. Over a waypoint, it copies the waypoint's coordinates.
- Hover a grouped head to see everyone in that group.

**Safe zones**
- To make one, click **New Safe Zone** on the Map tab. Click the corners on the map, or walk around the area pressing **Add My Position**. Then press **Finish**, type a name, pick a color and click **Save Zone**.
- To change one, click it on the map. You can then choose **Edit Shape** (drag the corners, drag a middle square to add a corner, or right-click a corner to remove it), **Rename**, **Color** or **Delete**.
- A message appears when you enter or leave a zone, with an optional sound and chat message.
- The zone's border shows as a colored line on the ground when you're within 48 blocks of it.
- The **Safe Zones** tab lists every zone, with Rename, Color, Map and Delete buttons.

**Waypoints**
- Each waypoint shows as a label in the world with its distance. Look toward a waypoint to see its name.
- The **Waypoints** tab lists them all, with Edit, Hide/Show, Map and Delete buttons.

**Death waypoints**
- When you die, a red "Death 14:32" waypoint is added where you died. The 3 most recent deaths are kept, and you can turn this off in Settings.

**Sharing**
- Every waypoint and zone has a **Share** button. It can post to everyone in chat or whisper to one player. Players without UltMap still see readable coordinates.
- When another UltMap player shares something, a message appears and it shows up at the top of the Waypoints and Safe Zones tabs, with **Add** and **Ignore**.
- **Codes** button: export all your waypoints, zones or both as one code (press Ctrl+C to copy it), or paste a code from a friend to import it. Anything you already have is skipped.

**Friends' web map**
- A private browser map at your own address, for example `map.opcdiscord.com`, merged from what every friend explores. It shows safe zones and waypoints that their owners mark **Web map: ON**, and live positions for friends who turn on **Share my live position**.
- Set it up in game under Y → Settings → **Friends' web map...**. It only uploads while you're on the server you bound it to.
- Server setup (VPS, PM2, Cloudflare tunnel): see [webmap/README.md](webmap/README.md).

**Party & SAO tab**
- **Party:** every online player is listed; click **Add** to put them in your party. Party members show **green** on both maps (heads get a green border, names are green). Players on your scoreboard team also count when the team has 8 or fewer players.
- **PK colors (nearby players):** with SAO installed, players near you show **orange** or **red** on both maps and the compass bar when SAO's gem over their head is orange or red. UltMap reads that gem from the player the game already has loaded, so it only works for players you could see anyway (never a radar of the whole server). If an SAO update stops that from working, click **PK** next to a name in the list to tag them orange or red yourself. Party members keep their party color.
- **Send to my party:** the Share screen whispers the waypoint or zone to each party member who is online (one whisper every 1.25 seconds, so the server's spam filter never kicks you). If your server has a party chat command, put it in `settings.json` as `"partyChatCommand": "p"` and it sends one message instead. **Accept shares from: Party only** ignores shares from anyone else.
- **Safe zone toasts:** "Entering Safe Zone" / "Leaving Safe Zone". They come from your drawn zones and from the server's own safe-zone messages in chat or the action bar. If the server words them differently, set `serverZoneEnterPhrase` and `serverZoneLeavePhrase` in `settings.json`.
- **Boss rooms:** a **Boss Room** waypoint (skull icon) drops where you first see a floor boss, or where a boss bar appears while you're in a labyrinth. To teach UltMap a new boss, aim at it, press Y, then click **Boss = mob I'm aiming at**. Any waypoint can use the boss or labyrinth icon (Edit → Icon).
- **NPCs:** town NPCs (player-shaped characters that aren't players, like SAO's «NPC»s and vanilla mannequins) show on both maps as small cyan diamonds. They never count as players. Switch them with **NPCs: ON/OFF** on the big map; hover one to see its name, or find it with the search box.
- **Compass bar:** a strip across the top of the screen with N/E/S/W, your waypoints and party members. The waypoint or party member you face shows its name and distance. It moves below boss bars.

**Style (Settings tab):** Square, Round or **SAO**. SAO is a round minimap with a thin glowing ring (it takes the safe zone's color while you're inside one) and SAO-style toasts. Choosing SAO also turns on the compass bar. **Players** can show as Heads, Dots or OFF.

**Settings tab:** every option is a clear ON/OFF button, and changes save right away. You can also open settings from the **Mods** menu: select UltMap, then **Config**.

In the Nether, the map shows the floor you're standing on instead of the roof.

## Files

| File | What it holds |
|---|---|
| `config/ultmap/settings.json` | Your settings |
| `config/ultmap/zones/<world>.json` | Safe zones, one file per world or server |
| `config/ultmap/waypoints/<world>.json` | Waypoints, one file per world or server |
| `config/ultmap/party/<world>.json` | Players you added to your party |
| `config/ultmap/pk/<world>.json` | Players you tagged orange or red |
| `ultmap/maps/<world>/<dimension>/` | The saved explored map (compressed) |

## Share code format (for Discord bots and tools)

A code is `ultmap1:` followed by **base64url** (no padding) of **raw DEFLATE** (no zlib header) of this JSON:

```json
{"v":1,
 "w":[{"n":"Base camp","d":"minecraft:overworld","x":120,"y":64,"z":-30,"c":4367861}],
 "z":[{"n":"Spawn","d":"minecraft:overworld","c":5036890,"p":[[-20,-20],[20,-20],[20,20],[-20,20]]}]}
```

`w` holds waypoints and `z` holds safe zones. `c` is an RGB color, an optional `i` is a waypoint icon (`"boss"` or `"labyrinth"`), and `p` is the list of corners as `[x, z]` block positions. UltMap treats codes from others as untrusted, and the importer enforces these limits:

- 256 KB of JSON at most, and 500 items
- 3 to 256 corners per zone
- Names up to 32 characters, with formatting codes removed
- Coordinates within ±30,000,000
- Dimensions in the form `namespace:path`
- Colors snapped to UltMap's palette

In Python: `zlib.decompress(base64.urlsafe_b64decode(s + '=='), -15)`.

## Building

You need **JDK 25**. Run:

```
gradlew build          (Windows: gradlew.bat build)
```

The jar is written to `build/libs/`. To test in a development client, run `gradlew runClient`.

If the project is on GitHub, every push builds the jar automatically. Open the **Actions** tab, then the latest run, and download **ultmap-jar** from its **Artifacts** section.
