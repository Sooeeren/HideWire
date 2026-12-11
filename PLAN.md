# Hide & Seek: Client-Side Minecraft Mod Plan

## 1. What it is

A **client-side Fabric mod** that turns any Minecraft server (including one owned by someone else, with no plugins) into a hide-and-seek game for a friend group:

- **Seeker wheel**: a spinning wheel picks the seeker, and every player sees the same spin.
- **Area picker**: a top-down map of the server where you click the zone you'll play in. A "numbered book" view is kept as a simple fallback.
- **Phase timer HUD**: Lobby, Spin, Pick Area, Hide, Seek, Reveal, with optional auto-screenshots.
- **Taunts**: hiders trigger a sound and particles at their own location, and other players with the mod hear it with positional audio.
- **Boundary check**: a HUD badge shows whether you're inside the play zone, with a big popup and sound when you leave.
- **Map creator**: an in-game editor that lets you draw zones on a top-down map and save them as a map pack, so you can reuse the setup on other servers.
- **Host model**: one player is the host and runs the game logic. Everyone else joins with a room code, and **nobody opens a port**.

> Everything happens on the clients. The Minecraft server never knows the game exists. That makes the mod work everywhere, but it's also **trust-based**: a modified client could cheat, which is fine for friends.

---

## 2. Tech stack

| Thing | Choice | Why |
|---|---|---|
| Loader | **Fabric** | Lightweight, quick updates, good client APIs |
| MC version | **1.21.x** (to confirm) | Matches whatever version the server runs |
| Language | Java 21 | Required by 1.21 |
| Libraries | Fabric API, **YACL** or Cloth Config (settings), ModMenu, Gson | Standard choices |
| Networking | **HiveMQ MQTT client** (see §4) | Small, async, supports WebSockets |
| Rendering | Vanilla `DrawContext` and `NativeImage` textures | No heavy UI library needed |

---

## 3. Architecture

```
hideandseek/
├─ core/
│  ├─ GameState        (phase, players, roles, seeker, zone, timers)
│  ├─ GamePhase        (LOBBY → SPIN → PICK_AREA → HIDE → SEEK → REVEAL)
│  ├─ HostController   (authoritative logic; only runs on the host)
│  └─ ClientMirror     (state copy on every client, applies host events)
├─ net/
│  ├─ Transport        (interface: connect, publish, subscribe)
│  ├─ MqttTransport    (default, see §4)
│  ├─ Protocol         (message types, JSON + version field)
│  └─ Crypto           (AES-GCM key derived from the room code)
├─ map/
│  ├─ MapPack          (zones, metadata, server address, map tiles)
│  ├─ Zone             (polygon in X/Z, optional Y min/max, name, color, number)
│  ├─ TileRecorder     (builds the top-down map from loaded chunks)
│  └─ ZoneMath         (point-in-polygon, distance to edge)
├─ ui/
│  ├─ WheelScreen
│  ├─ AreaPickerScreen (map + numbered list fallback)
│  ├─ MapEditorScreen
│  ├─ LobbyScreen      (host/join, room code, player list, settings)
│  └─ hud/             (timer, phase, zone badge, taunt cooldown, toasts)
└─ features/
   ├─ Taunts
   ├─ Screenshots
   ├─ SeekerBlind      (blocks the seeker's input + black overlay during HIDE)
   └─ FoundDetection
```

**Host-authoritative event model:** clients only send *requests* ("I want to taunt", "I left the zone", "I hit Player X"). The host checks them and broadcasts *events* ("phase changed to SEEK at time T", "Steve taunted at x,y,z"). Every client renders from those events. Random results, like the wheel outcome, are decided by the host, so nobody can rig the spin.

**Time sync:** the host sends `phaseEndsAt` as a timestamp. On join, each client measures its clock offset to the host with a simple ping/pong (NTP-style). All clients then show exactly the same countdown.

---

## 4. Syncing without opening a router port

### The core problem
Two home PCs behind routers can't connect to each other directly unless one of them opens a port. There are three ways around it:

| Option | Setup needed | Reliability | Verdict |
|---|---|---|---|
| **A. Public relay / message broker**: everyone connects *outward* to a public server that forwards messages | None, or a 5-minute one-time deploy | High | ✅ **Recommended** |
| B. Peer-to-peer hole punching (WebRTC/ICE with STUN) | Needs a signaling server anyway, and complex in Java | Fails on some NATs (mobile hotspots, CGNAT) | ❌ Too complex for the benefit |
| C. VPN tools (Tailscale, ZeroTier, playit.gg) | Every player installs something | High | ❌ You asked for no setup |
| D. Minecraft chat as the transport (hidden `/msg` lines) | None | Rate limits, spam kicks, servers may log or block it | ❌ Fallback only, if at all |

### Recommended design: host logic + relay transport
- The **host's PC runs all the game logic.** The relay is a "dumb pipe" that only forwards encrypted messages.
- Every client, host included, makes an **outgoing** connection to the relay. Outgoing connections are never blocked by routers, so **no port opening is needed.**
- **Room code** (for example `WOLF-4821`): the host generates it and everyone types it in. It decides the MQTT topic (`hns/<hash(code)>/…`) and the encryption key (AES-GCM, derived from the code with PBKDF2). Strangers on the broker see only encrypted noise.

**Transport is behind an interface, so you can choose either option and switch later:**
1. **v1 default, public MQTT broker over WebSocket** (for example HiveMQ's or EMQX's free public broker). This needs zero deployment and works immediately. The downside is that the broker isn't yours, and an outage on their side stops the game.
2. **v1.1 recommended upgrade, your own free Cloudflare Worker relay** (a WebSocket "room" using Durable Objects, about 60 lines of code, free tier). Deploy it once and set the URL in the mod config. It's more reliable and private.

Message volume is small: phase events, a position heartbeat about once per second for the boundary check and host overview, and taunts. Free tiers handle that easily.

**Host migration (stretch goal):** if the host disconnects, the client with the lowest join number takes over using the last state snapshot. Every client keeps one anyway.

---

## 5. Feature details

### 5.1 Lobby
- `H` key (rebindable) opens the Lobby screen with **Host game** or **Join game (room code)**.
- The player list shows Minecraft usernames and player heads, with ✅ for players who have the mod. Players without the mod can still play, but don't get the HUD.
- The host sets: map pack, hide time, seek time, taunt rules, screenshot options, and whether the seeker must stay out of the zone during HIDE.

### 5.2 Seeker wheel
- A full-screen wheel with one slice per player (name + head, different colors), and a ticking sound as the pointer passes slice borders.
- The host clicks **Spin**. The host picks the winner and a random number of extra spins, then broadcasts `{winner, spinSeed, startAt}`. Every client runs the same easing animation (fast start, slow `easeOutCubic` stop) and lands on the same slice at the same moment.
- Options: exclude last round's seeker, or weight players who have been seeker less often.
- The same wheel component can also be reused to **spin a random zone**.

### 5.3 Area picker (map, recommended)
- Shows the recorded top-down map of the current map pack, with zones drawn as tinted polygons labeled with a number and name.
- Hovering highlights a zone, and clicking selects it. Mode is set by the host:
  - **Host picks**
  - **Vote**: everyone clicks, and the zone with the most votes wins, ties broken by a spin
  - **Random**: uses the zone wheel
- **Book fallback**: a numbered list ("1 – Village Center, 2 – Spruce Forest…"), useful when no map tiles were recorded yet.
- Once a zone is chosen, everyone gets a waypoint or beacon-style beam to its center, so they can travel there before the HIDE phase starts.

### 5.4 Phases and timer HUD
```
LOBBY → SPIN → PICK_AREA → GATHER (optional: travel to zone, host presses Start)
      → HIDE (e.g. 90s) → SEEK (e.g. 10min) → REVEAL → back to LOBBY
```
- HUD in the top center shows the phase name, a large countdown, a progress bar, and players remaining. The color changes per phase.
- **During HIDE, for the seeker**: the mod blocks the seeker's own movement input and shows a black overlay ("Count to 90…"), all client-side. With the server's permission, it's even nicer if the seeker sits in a boat or a hole.
- Alerts at 10 s / 3 s / 0 s with title text and sounds.
- **Found detection**: when the seeker's client lands a hit on a hider (`AttackEntityCallback`), it sends `FOUND_CLAIM` and the host marks that hider as found. As backups, the hider can press "I've been found", and the host can toggle players manually.
- **End conditions**: all hiders found (seeker wins) or the timer runs out (remaining hiders win). Optional bonus: hint pings at set times during the seek (for example, a "hot/cold" hint for the seeker).

### 5.5 Screenshots (possible, opt-in)
- Minecraft's built-in screenshot function (`ScreenshotRecorder`) can be triggered from code.
- Automatic triggers (each can be toggled):
  - **End of HIDE**: each hider auto-captures their view, which becomes the "hiding spot proof".
  - **Found**: both seeker and hider capture.
  - **REVEAL**: a gallery screen shows everyone's hiding-spot shots.
- **Delivery:**
  - **Discord webhook** (recommended): paste a webhook URL in settings, and screenshots plus round results get posted to your Discord channel. Simple and reliable.
  - Through the relay: images are too large for MQTT messages, so they would be downscaled to about 480p JPEG and split into chunks. This is the fallback when there's no webhook.
- Players are always informed when a screenshot is taken. It's never hidden.

### 5.6 Taunts
- A hider presses a **Taunt key** and picks from a small radial menu: cat meow, goat horn, firework, "Over here!", and so on.
- The host checks the cooldown, then broadcasts `{player, x, y, z, soundId}`. Every client **plays the sound positionally at those coordinates** and spawns client-side particles there, so the seeker can hear where it came from.
- Rules set by the host: cooldown (for example 45 s), **forced taunts** (every hider auto-taunts every N minutes late in the SEEK phase), and optional bonus points per taunt.
- Limitation: players without the mod won't hear taunts. Text taunts in normal chat can work as a backup.

### 5.7 Boundary check (in / out of area)
- Every client checks its own X/Z position (and optional Y range) against the chosen zone polygon **every tick**, using point-in-polygon math. It costs almost nothing.
- **HUD badge** (bottom corner): 🟢 IN ZONE or 🔴 OUT OF ZONE, plus the distance to the edge, which turns yellow within 5 blocks.
- **When you leave**: a big red title "YOU ARE OUT OF THE AREA!", a warning sound, an arrow pointing back, and a **grace countdown** (for example 10 s).
- After the grace time runs out, the host is notified and everyone sees a toast: "Steve left the area!" The host decides the penalty: auto-reveal the player's position to the seeker, mark them as found, or warning only.
- Optional: draw the zone border in the world as a particle or translucent wall when you're close to it (client-side rendering only).

### 5.8 Map creator (graphical)
The goal is to make a new map for any server in about 10 minutes.

1. **Record tiles**: turn on "Recording" and fly or walk around the area. The `TileRecorder` reads loaded chunks and stores the top block color per X/Z (using the same color table vanilla maps use) in 512×512 PNG tiles in `config/hideandseek/maps/<pack>/tiles/`. Only areas you've loaded get captured, like a minimap.
2. **Editor screen**:
   - Pan and zoom the recorded map. Your own position and other players are shown as markers.
   - **Tools**: Polygon (click points, double-click to close), Rectangle, "Add my current position as a point", Move/Edit vertex, Delete.
   - For each zone: name, number, color, optional Y min/max, and spawn/waypoint position.
   - Snap to whole blocks, with an undo/redo history.
3. **Save and share**:
   - A map pack is a folder with `pack.json` and the tiles. It can also be exported or imported as a `.zip`.
   - When the host starts a game, the **host sends the zone data to all clients** over the relay. Zone data is small. Tiles are optional: they're sent downscaled, or clients record their own.
   - A pack stores the server address, so the mod can suggest the right pack automatically when you join that server.

`pack.json` example:
```json
{
  "version": 1,
  "name": "Bob's City",
  "server": "play.bobscity.net",
  "dimension": "minecraft:overworld",
  "zones": [
    { "id": 1, "name": "Village Center", "color": "#4CAF50",
      "points": [[120,-340],[260,-340],[260,-200],[120,-200]],
      "yMin": 50, "yMax": 120, "waypoint": [190, 70, -270] }
  ]
}
```

---

## 6. Protocol (message types)

Every message is shaped like `{v:1, type, from, ts, body}`, sent as AES-GCM-encrypted JSON.

| Direction | Type | Body |
|---|---|---|
| C→H | `JOIN` | username, uuid, modVersion |
| H→all | `STATE_SNAPSHOT` | full game state (on join and after each phase change) |
| H→all | `PHASE` | phase, startsAt, endsAt |
| H→all | `SPIN` | kind (seeker/zone), winner, seed, startAt |
| C→H | `VOTE_ZONE` | zoneId |
| H→all | `ZONE_SET` | zone data |
| C→H | `POS` | x, y, z, inZone (about 1 Hz) |
| C→H / H→all | `OUT_OF_ZONE` / `PLAYER_OUT` | player, position |
| C→H / H→all | `TAUNT_REQ` / `TAUNT` | player, pos, soundId |
| C→H / H→all | `FOUND_CLAIM` / `FOUND` | seeker, hider |
| H→all | `ROUND_END` | winners, stats |
| both | `PING` / `PONG` | clock sync |
| H→all | `MAP_CHUNK` | optional chunked map data or screenshots |

---

## 7. Milestones

| # | Milestone | Done when… |
|---|---|---|
| 0 | **Project setup**: Fabric template, ModMenu, config, keybinds | The mod loads and the `H` key opens an empty screen |
| 1 | **Networking**: Transport interface, MQTT, room codes, encryption, lobby, clock sync | 2 PCs on different networks see each other in the lobby |
| 2 | **Game loop**: phases, host controller, timer HUD | A full round runs with synced timers |
| 3 | **Seeker wheel** | Every client sees the same spin land on the same name |
| 4 | **Map recorder + map editor** | You can record an area, draw zones, and save a pack |
| 5 | **Area picker + boundary check** | Pick a zone on the map; IN/OUT badge, popup, and host alert work |
| 6 | **Found detection + seeker blind + round end** | A real game is playable start to finish |
| 7 | **Taunts** | Positional taunt sounds heard by everyone |
| 8 | **Screenshots** (Discord webhook + reveal gallery) | Hiding-spot shots get posted automatically |
| 9 | **Polish**: sounds, animations, stats, host migration, own Cloudflare relay | Ready to share with the group |

A playable MVP is milestones 0–6. Taunts and screenshots come after that.

---

## 8. Risks and limits

- **Server rules**: some servers ban client mods. This mod sends nothing unusual to the server, but check the rules for that server.
- **Trust-based**: clients could fake their position or ignore the seeker blind. That's acceptable for friends.
- **Public MQTT broker outages**: mitigated by the switchable transport and the planned self-hosted relay.
- **Map tiles only cover areas someone has loaded**: record each area once when creating the pack.
- **Players without the mod**: they can still play, but get no HUD, taunts, or boundary warnings.
- **Version updates**: rendering and screen code changes between Minecraft versions, so the mod targets one version at a time.

---

## 9. Open questions

1. Which **Minecraft version** does the server run? Is Fabric fine, or does anyone need Forge/NeoForge?
2. How many players usually play? This affects wheel size and vote rules.
3. Does the host also play, or are they more of a game master?
4. Is a **Discord webhook** OK for screenshots?
5. Start with the **public MQTT broker**, or deploy your own free Cloudflare relay from day one?
6. How are hiders found: **hit to tag**, being seen, or both?
