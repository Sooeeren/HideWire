<div align="center">

<img src="src/main/resources/assets/hideandseek/icon.png" width="128" height="128" alt="Hide & Seek icon">

# hidewire

### Hide & Seek for Minecraft, played on *any* server.

A client-side Fabric mod with a seeker wheel, area maps, phase timers, taunts, a tag ball and a storm-wall border.<br>
The server never sees any of it, and **nobody has to open a router port**.

[![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1_–_1.21.1-62B47A?style=for-the-badge&logo=minecraft&logoColor=white)](#-install)
[![Fabric](https://img.shields.io/badge/Fabric-Loader_+_API-DBD0B4?style=for-the-badge)](https://fabricmc.net/use/)
[![Client side](https://img.shields.io/badge/Side-Client_only-3C8DBC?style=for-the-badge)](#-how-the-syncing-works)
[![License](https://img.shields.io/badge/License-MIT-F5A623?style=for-the-badge)](LICENSE)

**[⬇ Download](../../releases/latest)** · [Screenshots](#-screenshots) · [Quick start](#-quick-start) · [A round](#-a-round) · [Game modes](#-game-modes) · [Build](#️-build-from-source)

</div>

---

## ✨ Features

<table>
<tr>
<td width="50%" valign="top">

🎡 **Seeker wheel**: everyone sees the same spin, with fair odds that grow each round you dodge it

🗺️ **Area maps**: record a top-down map of any server, draw play zones or let **Auto layout** make them, vote on where to play

⏱️ **Phases & timers**: travel, hide, seek, with a HUD you can drag wherever you like

🌩️ **Storm wall**: a glowing see-through wall marks the area border in the world

</td>
<td width="50%" valign="top">

❄️ **Tag ball**: seekers throw a mod-only snowball (`R`) to tag hiders from range

📸 **Seek events**: every 5 minutes something happens: an area split, a bounty, checkpoints, a capture zone...

✨ **Powerups & tasks**: decoys, smoke, ghost mode, x-ray, sonar, coins and a wiring puzzle (optional)

📣 **Taunts**: hiders play sounds at their real position (`G`)

🧟 **Five modes**: normal, infection, sardines, red vs blue teams and hot potato, plus prop hunt (turn into any block or mob, even an ender dragon) and a shrinking zone

🔒 **No port forwarding**: encrypted, signed messages over a relay, automatic host handover and map sharing

</td>
</tr>
</table>

## 📸 Screenshots

<table>
<tr>
<td width="50%"><img src="docs/screenshots/wheel.png" alt="Seeker wheel"><br><sub><b>Seeker wheel</b> with fair odds</sub></td>
<td width="50%"><img src="docs/screenshots/area-vote.png" alt="Area vote"><br><sub><b>Area vote</b> on the recorded map</sub></td>
</tr>
<tr>
<td><img src="docs/screenshots/map-editor.png" alt="Map editor"><br><sub><b>Map editor</b>: polygons, rectangles, circles</sub></td>
<td><img src="docs/screenshots/lobby.png" alt="Lobby"><br><sub><b>Lobby</b> with room code, ping and seeker odds</sub></td>
</tr>
<tr>
<td><img src="docs/screenshots/storm-wall.png" alt="Storm wall"><br><sub><b>Storm wall</b> marking the area border</sub></td>
<td><img src="docs/screenshots/area-split.png" alt="Area split"><br><sub><b>Area split</b> seek event with the phase HUD</sub></td>
</tr>
</table>

<p align="center"><img src="docs/screenshots/hide-blind.png" width="60%" alt="Seeker blinded during the hide phase"><br><sub>The seeker is blinded and frozen while the others hide</sub></p>

## ⬇ Install

1. Install **[Fabric Loader](https://fabricmc.net/use/)** and **[Fabric API](https://modrinth.com/mod/fabric-api)** for your Minecraft version.
2. Grab the jar for your version from **[Releases](../../releases/latest)** and drop it into `.minecraft/mods`. Everyone who wants the HUD needs it.

| Minecraft | Jar | Java |
|:---:|---|:---:|
| 1.20.1 | `hide-and-seek-1.8.0+mc1.20.1.jar` | 17+ |
| 1.20.4 | `hide-and-seek-1.8.0+mc1.20.4.jar` | 17+ |
| 1.20.6 | `hide-and-seek-1.8.0+mc1.20.6.jar` | 21+ |
| 1.21.1 | `hide-and-seek-1.8.0+mc1.21.1.jar` | 21+ |

> [!NOTE]
> Everyone in a room should use the same mod version. Players on different Minecraft versions *should* be able to share a room, since every version uses the same messages (not tested yet).

## ⌨️ Keys

Rebindable under **Options → Controls → Hide & Seek**.

| Key | Action |
|:---:|---|
| `H` | Main menu: host/join, players, settings, map packs |
| `M` | Area map (vote/pick during area selection, view anytime) |
| `G` | Taunt (hiders, during the seek phase) |
| `R` | Throw the tag ball (seekers) |
| `Y` | Party chat: only players in your room see it (or type `/hc <message>`) |
| `V` | Use a powerup (when the host turned powerups on) |
| `P` | Disguise as a block or mob (hiders, when *Prop hunt disguises* is on; with *Disguise as anything*, search every block and mob) |
| `J` | Your tasks: coins, checkpoints and the wiring puzzle |

## 🚀 Quick start

1. **Make a map pack once per server.** Press `H`, type a name (e.g. `Bob's City`) and click **Create**. Click **Record map** and fly or walk over the play areas; the mod draws a top-down map from the chunks you load. Then click **Edit map** and draw your zones, or click **Auto layout** in the editor: it fills the space around you with areas in mixed shapes (pick how many and how big), skips ocean, names them after the biome and switches map recording on. Press it again for a new layout; areas you drew yourself are kept.
2. **Host:** `H` → **Host a new room** → **Copy room code** and send it to your friends.
3. **Friends:** `H` → paste the code → **Join room**.
4. **Host:** pick the map pack, tweak **Game settings...** if you like, then **▶ Start round**.

<details>
<summary><b>🖊️ Map editor controls</b></summary>

<br>

| Tool | How |
|---|---|
| **Polygon** | Click the corners, then click the green dot or press Enter. `P` adds your current position as a corner. |
| **Rectangle** | Drag. |
| **Circle** | Drag from the center outwards. |
| **More corners** | A selected area shows a **+** in the middle of every edge. Drag a + to add a corner there (a rectangle becomes an L in two drags). Right-click a corner to remove it. |
| **Move an area** | Drag inside the selected area. |
| **Select** | Click a zone, drag the white dots to move corners, rename or recolor it in the side panel. Optional Y range and waypoint. |
| **Undo / redo / save** | `Ctrl+Z` / `Ctrl+Y` / `Ctrl+S` |

</details>

## 🎮 A round

| Phase | What happens |
|---|---|
| 🎡 **Spin** | Everyone sees the same wheel pick the seeker. |
| 🗺️ **Choose area** | The map opens: everyone votes / host picks / random wheel (setting). |
| 🧭 **Travel** | A big arrow and distance point to the area. Hiding starts when the travel timer ends (default 1 min) or as soon as everyone is inside. The host can start it early. Can be turned off. |
| 🙈 **Hide** | The seeker's screen goes black and their movement is frozen. Hiders get the timer. |
| 🔍 **Seek** | Seekers tag hiders by hitting them or with the tag ball. Hiders can taunt. Optional forced taunts every N minutes. |
| 🏁 **Round over** | Results, highlights (longest hidden, closest call, longest tag-ball hit, most points) and a map with everyone's paths and hiding spots, then back to the lobby. |

### Seek events

With **Seek events** on (default), something happens every few minutes of the seek phase (default 5). The host picks which events, in which order, and how often under **Game settings → Events**, or lets the mod pick a few at random each round. The default order is the first four:

| Event | What happens |
|---|---|
| **Area split** | The area is cut in two, shown on the map and in the world with a gold wall; seekers see which half each hider is in |
| **3rd-person pic** | A reminder to share a third-person screenshot |
| **1st-person pic** | Now a first-person one |
| **Distances, no sneak** | Everyone sees their own rounded distances to the others; sneaking hiders glow |
| **Everyone taunts** | Every hider plays a taunt at once |
| **Checkpoints** | Hiders must visit some beacons before a deadline or get revealed; reward: a powerup |
| **Capture zone** | A circle appears; a hider who stands in it for 20 s gets points and a powerup |
| **Bounty** | One hider is worth double |
| **Seeker beacon** | The first seeker to reach it sets off a sonar ping |
| **Sonar ping** | Every hider makes a short sound where they are |

### Powerups, tasks and points

The host can turn on **powerups** under **Game settings → Extras**: earned from tasks, or handed out on a timer. You hold two at most and use them with `V`.

| Hiders | Seekers |
|---|---|
| **Ghost**: invisible to seekers for 8 s | **Sonar**: every hider makes a sound |
| **Decoy**: a copy of you that seekers can waste a tag on | **Heartbeat**: beats faster the closer a hider is |
| **Ventriloquist**: a taunt up to 30 blocks away | **X-ray**: hiders outlined through walls for 3 s |
| **Smoke bomb**: blinds seekers who walk in | **Footprints**: where hiders walked in the last 30 s |
| **Shield**: the next tag within 10 s doesn't count | **Scatter shot**: 5 tag balls in a cone |
| **Radar**: which way the nearest seeker is | **Scanner**: how many hiders are within 40 blocks |
| **Slow**: seekers move at 60% speed for 5 s | |

**Tasks** (`J`): collect coins spread over the area, or solve a short wiring puzzle (which makes noise while you're at it). **Points**: finding hiders, surviving, taunting while a seeker is close, coins, tasks and tag-ball hits all score. The lobby shows everyone's score for the session; it's saved per room code and comes back when the host opens the same code again. When you leave, you get a summary with everyone's stats.

Tag balls are **unlimited** by default; the host can give seekers a limited number (*Tag balls*), and a used ball then comes back after 20 s. There are 14 **taunts** (`G`), each with its own cooldown: louder ones take longer and score more. **Prop sound** makes your disguise's own noise: a pig oinks, a dragon growls, a barrel clunks.

<details>
<summary><b>📺 On screen during a round</b></summary>

<br>

- The left side lists every phase with its time; the current one is highlighted with its countdown.
- The top box shows the phase, timer, **the area you're playing in** and your role. When you're outside the area, an arrow under it points the way back.
- A **storm wall** glows along the area border in the world, brightest at foot level, so you can see the edge from far away.
- **Move HUD** (bottom right of the `H` menu) lets you drag every HUD piece where you want it. Right-click a piece to reset it.

</details>

<details>
<summary><b>⚖️ Rules & fairness</b></summary>

<br>

- **No flying:** during hide and seek the mod switches off flying (e.g. a paid `/fly`). If the server keeps you flying, or you're in spectator mode, your screen goes black until you land and the host gets a message.
- **No freecam:** if a seeker's camera leaves their body (a freecam mod), their screen goes black, the mod tries to switch the Freecam mod off, and the host gets a message. Third person (`F5`) is still allowed.
- **Seekers on the map:** during hide and seek, seekers show up as red dots on the area map (`M`) for everyone. The host can turn this off with *Seekers on the map*.
- **Stay near your spot:** during seek, if a hider moves more than the *Hiding spot radius* (default 15 blocks, set it in the game settings, `Off` disables it) from where they were when seeking began, everyone gets a message. Hiders see a warning as they get close to the limit.
- **Join & leave messages:** players joining, leaving, losing connection (no sign of them for 45 s) or reconnecting are announced in chat as grey `[Party]` lines.
- **Seeker odds:** with *Fair odds* (default), your chance of becoming seeker grows by one ticket every round you aren't picked and resets when you are. Wheel slices are sized by those chances and show the %. The lobby lists everyone's chance and their ping. *Equal* gives everyone the same chance.
- **Area vote:** in *Everyone votes* mode the host's vote counts like everyone else's, and ties are decided randomly.
- **Area boundary:** a badge shows **IN AREA / OUT OF AREA** and the distance to the edge. Leave the area and you get a warning and a grace countdown; after that the host is notified and the penalty from the settings applies: warn only, reveal your position to the seeker, or count as found.
- **Backups:** a hider can click **I've been found** in the `H` menu. During seek the host can toggle **Found** for anyone. Players without the mod can be added with **Add players from tab list**: they're on the wheel and can be tagged, but get no HUD.

</details>

## 🎡 Custom wheel picture

The host can put a picture on the wheel: drop a PNG into `config/hideandseek/wheel/` (or click **Open folder**), then pick it under **Game settings → Wheel picture**.

- **Whole wheel**: one picture across the whole wheel (cropped to a square), turning with it
- **Repeat in every slice**: the picture again in every slice, its top along the rim

Pictures are shrunk to 256 px and sent to everyone in the room automatically. **Preview** shows how it looks. The host's choice is remembered for the next room.

## 🧟 Game modes

Host: `H` → **Game settings** → **Mode**

| Mode | When a hider is found... | Seekers win when | Hiders win when |
|---|---|---|---|
| **Normal** | they're out and spectate | everyone is found | the timer runs out |
| **Infection** | they become a seeker | everyone is infected | someone survives the timer |
| **Sardines** | one player hides, everyone else seeks; whoever finds the hider hides with them | – | the last seeker still looking loses |
| **Teams** | red and blue both hide and hunt each other; tagged players are out | – | the team with more points (or the last team standing) wins |
| **Hot potato** | the tagger hands over "it"; no tag-backs for 5 s | – | whoever is "it" when the timer ends loses |

More options for any mode: **several seekers** (the wheel spins once per seeker), **prop hunt** (hiders look like a block or mob, `P`; turn on *Disguise as anything* for every block and mob in the game, ender dragon included), a **shrinking zone** that closes in during seek, and a **ready check** before the round starts. **Presets** save and load a whole set of rules. Built in: Classic, Party, Quick round, Big group, Prop hunt, Infection, Sardines, Team battle, Hot potato and Chaos (everything on).

Players who join mid-round, and hiders who are out, **spectate**: they see everyone outlined and can cycle through players with the arrow keys.

> [!TIP]
> **Seekers always glow red** for everyone with the mod, from the wheel result until the round ends. Newly infected players start glowing too.

## 🔌 How the syncing works

```
  Player A ──┐                          ┌── Player B
             ├──►   MQTT relay   ◄──────┤
  Host ──────┘  (only passes messages)  └── Player C
```

Everyone connects *outward* to an MQTT relay (default: the free public `tcp://broker.hivemq.com:1883`). The host's PC runs all the game logic. Every message is encrypted with **AES-GCM** using a key derived from the room code (PBKDF2, and the relay topic comes from the same secret, so it doesn't give the code away), so other users of the public relay can't read anything. Each player also signs their messages with their own Ed25519 key, so nobody in a room can act in another player's name, and recorded messages can't be sent again.

If the public relay is down or a network blocks port 1883, change **Relay** in the `H` menu (before joining), e.g. `tcp://broker.emqx.io:1883` or `wss://broker.hivemq.com:8884/mqtt`. Everyone in the room must use the same relay.

<details>
<summary><b>👑 Host handover</b></summary>

<br>

If the host leaves, the room keeps going and the next player in line (players with the mod, in join order) becomes host.

- **Host quits normally:** the next player takes over immediately.
- **Host crashes or loses internet:** after ~15 s of silence the next player takes over; if they're gone too, the one after them ~8 s later, and so on.
- **The round** continues with the same timers. If the old host was the seeker, everyone goes back to the lobby.
- **If the old host returns,** it rejoins as a normal player. If two players ever host at once, the newer host wins.

</details>

<details>
<summary><b>🗺️ Automatic map sharing</b></summary>

<br>

When you join, the host's map images download automatically ("Downloading map x/y" in the HUD). You only receive images you're missing or that differ, plus the areas. Everything is saved as a normal map pack, so you keep the map and can host with it later. The host re-announces its map every 2 minutes.

> If you already have your *own* pack with the same name, its images are replaced by the host's where they differ. Your areas are left alone.

</details>

<details>
<summary><b>📁 Files</b></summary>

<br>

| Path | Contents |
|---|---|
| `config/hideandseek/config.json` | relay, active map pack |
| `config/hideandseek/maps/<pack>/pack.json` | zones (share this to give friends the map) |
| `config/hideandseek/maps/<pack>/tiles/*.png` | recorded map images |
| `config/hideandseek/presets/*.json` | your saved game-rule presets |
| `config/hideandseek/scores/<room>.json` | session scores per room code |
| `config/hideandseek/identity.key`, `identity-dh.key` | your signing and encryption keys (keep them private) |

</details>

## 🛠️ Build from source

All versions at once (jars end up in `dist/`):

```powershell
.\build-all.ps1
```

One version only: `.\gradlew build -Pmc=1.20.1` (jar in `build/libs/`).

Upload all versions to Modrinth: set `MODRINTH_TOKEN` to a Modrinth personal access token, put the changelog in `changelogs/<version>.md`, then run `.\build-all.ps1 -Modrinth` (add `-DryRun` to check without uploading).

Each supported version has a file in `versions/`. Code that differs between Minecraft versions lives in `src/compat/<group>/`: `mc1201` = 1.20–1.20.1, `mc1204` = 1.20.2–1.20.6, `mc1211` = 1.21–1.21.1. To add a version, add a `versions/<mc>.properties` pointing at the matching compat group.

<details>
<summary><b>🧪 Testing with two dev clients</b></summary>

<br>

```powershell
.\gradlew runClient "-PhnsDev1=-Dhideandseek.autohost=TEST-1234"
```
```powershell
.\gradlew runClient2 "-PhnsDev2=-Dhideandseek.autojoin=TEST-1234"
```

| Switch | Effect |
|---|---|
| `-Dhideandseek.autostart=infection` / `normal` | host starts a fast round automatically |
| `-Dhideandseek.autotag=true` | a seeker tags every hider automatically |
| `-Dhideandseek.autoleave=30` | leave the room after 30 s |
| `-Dhideandseek.autochat=hello` | send `hello` to the party chat once in the room |
| `-Dhideandseek.shotseekmap=true` | as a hider in the seek phase, open the map and save a screenshot |
| `-Dhideandseek.autoscreens=true` | open the wheel/map on the title screen and save screenshots |
| `-Dhideandseek.stageSeconds=20` | seek events every 20 s instead of 5 min |
| `-Dhideandseek.nograb=true` | never capture the mouse cursor (handy while you keep working) |
| `-Dhideandseek.preset=Party` | with `autostart`: start from a built-in preset (powerups every 15 s); write spaces as `_`, e.g. `Prop_hunt` |
| `-Dhideandseek.autopowerup=true` | as a hider, use every powerup right away |
| `-Dhideandseek.autodisguise=block:barrel` | as a hider, disguise once the seek phase starts (`mob:ender_dragon` works with *Disguise as anything*) |
| `-Dhideandseek.shotprops=true` | as a seeker, walk up to a hider every 15 s and save a screenshot |
| `-Dhideandseek.shotui=true` | screenshots of the disguise picker, the taunt wheel and Auto layout |

`gradlew test` runs the unit tests (area geometry, encryption, replay checks, seek events and whole rounds of every mode through a fake room).

The full design notes are in [PLAN.md](PLAN.md).

</details>

## ⚠️ Limits

- The host decides every tag, signs every message and checks distances, but a modified client can still see what the mod shows it (for example seekers on the map). Fine for a friend group.
- The map only shows areas someone has recorded. The host shares whatever they have.
- If every player with the mod leaves, the room ends.

---

<div align="center">
<sub>Made by Soeren · MIT licensed · Not affiliated with Mojang or Microsoft</sub>
</div>
