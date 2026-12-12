# 🎄 SodiumPvP — Christmas Duels Server (Java + Bedrock)

A professional **1v1 duels + FFA** server on **Paper 26.3** with **GeyserMC + Floodgate**, so
**Bedrock players (phone/Xbox/Windows 10, console) join the same world as Java players — no Xbox account needed.**

Everything is Christmas-themed: snowy lobby, decorated spawn, themed arenas, festive scoreboard/titles.

## Play

| Port | Used by |
|---|---|
| `25565/tcp` | Minecraft Java |
| `19132/udp` | Minecraft Bedrock (Geyser) |

On join you spawn in the Christmas lobby with a **hotbar**: 🎄 Unranked Duels · 🏆 Ranked Duels · 🏆 Tournaments · ⚔ FFA ·
📊 Stats · ⚙ Settings. Clicking opens kit menus. Also works with commands:

```
/duel <player> [kit] [ranked]     challenge someone
/duel accept · /duel deny         answer a challenge
/duel queue [kit]                 unranked auto-match
/duel ranked [kit]                ranked auto-match (ELO-based)
/duel leave                       leave duel / queue
/ffa [kit|leave]                  free-for-all arena
/duel stats [player] · /duel top  stats GUI + leaderboard
/duel kits                        list kits
/tournament [(list)]               24/7 tournament status (Sword + Diamond SMP)
/tournament join <sword|smp>       enter/leave a tournament
/spawn                            lobby
```

**Kits (MCTier gamemodes + subtiers):** Sword HT1 · Sword LT1 · Diamond SMP HT1 · Diamond SMP LT1 ·
Axe HT1 · Axe LT1 · Archer · NoDebuff — each kit has its **own themed arena**. HT1 = full high-tier meta set
(diamond gear, strong enchants, more healing); LT1 = the lighter low-tier variant (iron/chainmail, weaker
enchants, less healing). Enchantments are declared in config (`"DIAMOND_SWORD x1 SHARPNESS:3"`).

**Tournaments (24/7)** 🏆 Two always-on single-elimination brackets loop forever while the server is up:
**Sword Tournament** (Sword HT1) and **Diamond SMP Tournament** (Diamond SMP HT1). Registration opens
(90s by default, config `tournaments.registration-seconds`) → up to 8 players → semifinals/final →
champion crowned (1,000 coins; runner-up 300; semifinalists 100) → the next cycle starts immediately.
Join via the **Tournaments hotbar item (Beacon)**, `/tournament join sword|smp`, or `/tournament` for status.
Players who log out mid-bracket give their opponent a bye. Admins: `/tournament start <id>` /
`/tournament cancel <id>`. Everything (bracket size, timers, prizes, kits) is in `config.yml → tournaments`.
(sword = castle courtyard, archer = icy ranges, axe = lumber camp, nodebuff = crystal grotto).
Extras: ELO + ranks (Bronze→👑 Legend), coins, win streaks, lobby scoreboard, duel countdowns,
kit snapshots restored after matches, challenge timeouts, tab-complete.

Bundled plugins: **SodiumPvP** (custom, source in `plugins-src/lemonduels/`),
LuckPerms (ranks/permissions), WorldEdit (building), ViaVersion (older Java versions), Geyser + Floodgate +
**MCXboxBroadcast** (Xbox Live broadcast, see below).

## Xbox Live broadcast (MCXboxBroadcast standalone) 🎮

[MCXboxBroadcast](https://github.com/MCXboxBroadcast/Broadcaster) (pinned release `167`) runs here as
the upstream **Standalone** jar — its own always-on process next to Paper+Geyser — for maximum
customizability. It pings Geyser on `127.0.0.1:19132`, syncs the session MOTD/details to Xbox Live,
and SodiumPvP shows up in the Xbox/Windows Bedrock **Friends tab** as a joinable session for friends
of the bot account. No extra ports.

**It runs all the time, in every launch mode:**

| Mode | How it stays on |
|---|---|
| Docker | `mcxboxbroadcast` compose service (`restart: unless-stopped`, shares the minecraft network namespace) |
| Bare metal | `start.sh` auto-starts it in the background; `watchdog.sh` keeps both alive |
| systemd | `deploy/mcxboxbroadcast.service` next to `minecraft-duels.service` |
| Windows | `start.bat` launches it in its own window |

Disable anytime with `MCXBOXBROADCAST=off`, or stop it standalone via `touch mcxboxbroadcast/stop-mcxbox`.

**Fully customizable:** live config is seeded on first run to `mcxboxbroadcast/config/config.yml`
(template: `deploy/mcxboxbroadcast-config.yml`) — session address/port/update rate, friend-sync
(auto-accept friend requests, auto-invite, expiry), and Slack/Discord webhook notifications for
expired sessions. Edit, restart the broadcaster, done.

**One-time sign-in (server owner only — needs your Xbox login):**

1. Start the server; the broadcaster log (`mcxboxbroadcast.log`, or `journalctl -u mcxboxbroadcast -f`)
   shows: `To sign in, use a web browser to open https://www.microsoft.com/link and enter the code XXXXXXXX`
2. Open that link, enter the code, and sign in with the **bot/alt Xbox account** (upstream recommends
   an alt account, since the tool emulates a Minecraft client).
3. On Xbox/Windows, send a friend request **to** that bot account (auto-accept is on by default).
4. In the Bedrock **Friends tab** the bot account appears online, playing Minecraft — join SodiumPvP from there.

Login tokens live in `mcxboxbroadcast/` — credential material, git-ignored here; never commit or share it.

## Run it (24/7 options)

**Docker (recommended 24/7):**
```
docker compose up -d --build
docker logs -f sodiumpvp
```
`restart: unless-stopped` + healthcheck keep it up. Data lives in `./server`.

**Bare metal / VPS:** `./start.sh 4G` (downloads pinned jars + Java 25 if needed),
or `./watchdog.sh` for auto-restart, or the systemd unit in `deploy/minecraft-duels.service`.

**Windows:** `start.bat`

"24/7" means the machine must stay on — a VPS, home PC/server or cloud host running the above.

## Admin / operators 🎄

```
/sodiumadmin
```
Checks first: **only server operators** (OP, or the `sodiumpvp.admin` permission) can open it —
everyone else gets refused. The panel is a full GUI and **everything is customizable in-game**:

- **Build Starter Pack** — (re)builds the Christmas lobby + one themed arena per kit around world spawn
- **Kits** — rename (chat prompt), enable/disable, cycle GUI icons
- **Arenas** — build a kit arena at your location, teleport to arenas, delete arenas, set lobby spawn
- **Server Settings** — countdown, challenge timeout, ELO swing/range, coin rewards, Christmas theme on/off, MOTD
- **Broadcast** a message to everyone · **Restart** the server (shift-click to confirm) · **Reload config**

On **first run** the spawn + kit arenas are built automatically — just join and play.
Kits/settings also live in `plugins/SodiumPvP/config.yml` on the server.

## Files

The companion Christmas plugin source archives and resource pack are in
[`downloads/christmas-bundle/`](downloads/christmas-bundle/README.md).

```
Dockerfile  docker-compose.yml  docker-entrypoint.sh   Docker 24/7 path
start.sh  start.bat  watchdog.sh                       bare-metal launchers + auto-restart
server.properties  geyser-config.yml                   server + Bedrock config
plugins/SodiumPvP.jar                                  prebuilt plugin (source: plugins-src/lemonduels/)
deploy/minecraft-duels.service                         systemd unit
deploy/build-workflow.yml.example                      CI workflow (activate by copying to .github/workflows/build.yml)
```

Pinned: Paper `26.3-273`, Geyser `2.12.2-b1333`, Floodgate `2.2.5-b141`, Java 25.
Source build: `gradle -p plugins-src/lemonduels build` → `SodiumPvP.jar`.

> SodiumPvP is a community server pack; not affiliated with Mojang or Microsoft.
