# LemonDuels — Minecraft Duels Server (Java + Bedrock)

A 1v1 **duels** server for Minecraft Java 26.3 (Paper) with **GeyserMC + Floodgate**, so
**Bedrock players (phone / console / Windows Bedrock) join the same world with no Xbox
account** and fight Java players in the same arena with the same kits.

```
Java players  ── TCP 25565 ──┐
                             ├── Paper 26.3 + LemonDuels (kits, queue, stats/ELO)
Bedrock players ─ UDP 19132 ─┘   via GeyserMC + Floodgate
```

## What's included

| Piece | What it does |
|---|---|
| **Paper 26.3** (build 273) | Server core. Java 25 required. |
| **LemonDuels** (custom, `plugins-src/`) | 1v1 duels: challenges, matchmaking queue, 4 kits (Sword/Archer/Axe/NoDebuff), countdown, inventory snapshot/restore, win-loss-streak-ELO stats, `/duel top` leaderboard. Auto-builds a starter arena at spawn on first run. |
| **GeyserMC + Floodgate** | Bedrock players join a Java server, no Microsoft account needed (`auth-type: floodgate`). |
| **LuckPerms 5.5.95** | Permissions (e.g. `lemonduels.admin`). |
| **WorldEdit 7.4.6** | Build/edit the arena, lobby and maps in-game. |
| **ViaVersion 5.13.0** | Lets newer/older Java clients connect. |

All third-party jars are **pinned** and downloaded automatically by the start scripts /
Docker build — nothing bulky is committed except the small custom `LemonDuels.jar`
(its source is in [`plugins-src/lemonduels`](plugins-src/lemonduels) if you want to
rebuild or tweak it).

## Run it (24/7)

### Option A — Docker (recommended for always-on)
```bash
docker compose up -d --build
docker logs -f lemonduels      # first boot takes a few minutes
```
Compose uses `restart: unless-stopped` + a healthcheck on TCP 25565, so the server
comes back after crashes/reboots. World and configs persist in `./server`.

> **Important:** a server that is "24/7" must run on a machine that is on 24/7 —
> a VPS (see `deploy/`) or your own always-on PC. A laptop that sleeps will sleep
> the server too.

### Option B — Bare metal (Linux/macOS)
```bash
./start.sh 4G        # downloads jars, accepts EULA, runs the server
```
Java 25+ is auto-downloaded into `./.jdk25` if missing.

For crash-proof 24/7 on a VPS, use the watchdog (restarts the server if it exits):
```bash
./watchdog.sh 4G     # or install deploy/minecraft-duels.service with systemd
```

### Option C — Windows
```bat
start.bat 4G
```
Requires Java 25+ on PATH (https://adoptium.net/temurin/releases/?version=25).

### Ports to open (router / firewall / VPS panel)
- `25565/tcp` — Java edition
- `19132/udp` **and** `19132/tcp` — Bedrock edition (Geyser)

## Join & play

- **Java:** add server `YOUR-IP:25565`
- **Bedrock:** Servers → Add Server → address `YOUR-IP`, port `19132`

First run builds the duel arena at world spawn automatically — players can duel
immediately. In game:

```
/duel <player> [kit]   challenge a player (sword, archer, axe, nodebuff)
/duel accept|deny      respond to a challenge
/duel queue [kit]      auto-match with a waiting player
/duel leave            forfeit current duel
/duel kits             list kits
/duel stats [player]   wins / losses / streak / ELO
/duel top              leaderboard
/spawn                 back to lobby
```

Admins (permission `lemonduels.admin`, OP by default):
```
/duel admin buildarena     rebuild lobby+arena where you stand
/duel admin setlobby|setarena1|setarena2
/duel admin reload
/setspawn
```

Kits, countdown and ELO swing are editable in `server/plugins/LemonDuels/config.yml`
after first start. Stats persist in `server/plugins/LemonDuels/stats.yml`.

## Project layout

```
Dockerfile / docker-compose.yml   Containerised 24/7 server
start.sh / start.bat              No-Docker launchers (pinned downloads)
watchdog.sh                       Bare-metal restart loop
deploy/minecraft-duels.service    systemd unit for VPS hosting
plugins/LemonDuels.jar            Prebuilt custom duels plugin
plugins-src/lemonduels/           LemonDuels source (Paper 26.3 API, Java 25)
geyser-config.yml                 Geyser config (Floodgate auth)
server.properties                 Paper settings (applied on first start)
deploy/build-workflow.yml.example  CI workflow (activate by copying to .github/workflows/build.yml)
```

Rebuild the plugin yourself:
```bash
gradle -p plugins-src/lemonduels build   # needs JDK 25
cp plugins-src/lemonduels/build/libs/LemonDuels.jar plugins/LemonDuels.jar
```

## Updating

Versions are pinned in `Dockerfile`, `start.sh` and `start.bat`. To update Paper /
Geyser / plugins, change those URLs (Paper: https://papermc.io/downloads/paper ·
Geyser: https://geysermc.org/download), then restart. Back up `./server` first.

## Notes & limits

- LemonDuels supports **one arena at a time** (two spawns). Multiple simultaneous
  arenas would need a match-per-arena allocator — a natural next feature.
- `online-mode=true`: Java players need a real Minecraft account; Bedrock players
  join account-free through Floodgate.
- Server console: with Docker use `docker attach lemonduels` (or exec), with
  `watchdog.sh` type in its terminal, with systemd use `journalctl -u minecraft-duels -f`.

Built for sodiumpvp. Have a Bedrock friend test the 19132 port — that's the one
firewalls most often block!
