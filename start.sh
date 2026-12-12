#!/bin/sh
# No-Docker launcher for Linux/macOS: downloads pinned jars, then starts Paper+Geyser.
# Usage: ./start.sh [memory]     e.g. ./start.sh 4G   (default 2G)
set -eu
cd "$(dirname "$0")"
MEMORY="${1:-2G}"
DIR=server
mkdir -p "$DIR/plugins"

PAPER_URL="https://fill-data.papermc.io/v1/objects/2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364/paper-26.3-273.jar"
GEYSER_URL="https://download.geysermc.org/v2/projects/geyser/versions/2.12.2/builds/1333/downloads/spigot"
FLOODGATE_URL="https://download.geysermc.org/v2/projects/floodgate/versions/2.2.5/builds/141/downloads/spigot"
LUCKPERMS_URL="https://cdn.modrinth.com/data/Vebnzrzj/versions/kDV5uNjT/LuckPerms-Bukkit-5.5.95.jar"
WORLDEDIT_URL="https://cdn.modrinth.com/data/1u6JkXh5/versions/YFnqiUlL/worldedit-bukkit-7.4.6.jar"
VIAVERSION_URL="https://cdn.modrinth.com/data/P1OZGk5p/versions/pUWEudRB/ViaVersion-5.13.0.jar"

dl() { [ -s "$2" ] || { echo "Downloading $1 ..."; curl -fsSL -o "$2" "$3"; }; }
dl Paper      "$DIR/paper.jar"                 "$PAPER_URL"
dl Geyser     "$DIR/plugins/Geyser-Spigot.jar" "$GEYSER_URL"
dl Floodgate  "$DIR/plugins/floodgate-spigot.jar" "$FLOODGATE_URL"
dl LuckPerms  "$DIR/plugins/LuckPerms-Bukkit.jar"   "$LUCKPERMS_URL"
dl WorldEdit  "$DIR/plugins/worldedit-bukkit.jar"   "$WORLDEDIT_URL"
dl ViaVersion "$DIR/plugins/ViaVersion.jar"         "$VIAVERSION_URL"
# MCXboxBroadcast runs as a separate always-on process (standalone jar),
# started in the background below; MCXBOXBROADCAST=off disables it.
# Custom SodiumPvP plugin (source in plugins-src/, prebuilt jar in plugins/)
[ -f plugins/SodiumPvP.jar ] && cp -f plugins/SodiumPvP.jar "$DIR/plugins/SodiumPvP.jar"

[ -f "$DIR/server.properties" ] || cp server.properties "$DIR/server.properties"
mkdir -p "$DIR/plugins/Geyser-Spigot"
[ -f "$DIR/plugins/Geyser-Spigot/config.yml" ] || cp geyser-config.yml "$DIR/plugins/Geyser-Spigot/config.yml"
[ -f "$DIR/eula.txt" ] || { echo "ACCEPTING THE MINECRAFT EULA (https://www.minecraft.net/en-us/eula)"; printf 'eula=true\n' > "$DIR/eula.txt"; }

JAVA=java
if ! java -version 2>&1 | grep -qE '"(2[5-9]|[3-9][0-9])\.'; then
  # No Java 25+ found: fetch a private Temurin 25 JRE next to this script.
  if [ ! -x .jdk25/bin/java ]; then
    echo "Java 25+ not found — downloading Temurin JRE 25 into ./.jdk25 ..."
    OS=$(uname -s); ARCH=$(uname -m)
    case "$ARCH" in arm64|aarch64) A=arm64;; x86_64) A=x64;; *) echo "Unsupported arch $ARCH"; exit 1;; esac
    case "$OS" in Linux) P=linux;; Darwin) P=mac;; *) echo "Unsupported OS $OS"; exit 1;; esac
    curl -fsSL "https://api.adoptium.net/v3/binary/latest/25/ga/$P/$A/jre/hotspot/normal/eclipse" | tar -xz -C . 
    mv "$(ls -d jdk-25* 2>/dev/null | head -1)" .jdk25
  fi
  JAVA=.jdk25/bin/java
fi
case "$JAVA" in */*) JAVA="$PWD/$JAVA";; *) JAVA="$(command -v "$JAVA")";; esac
echo "Java: $($JAVA -version 2>&1 | head -1) | RAM: $MEMORY | Bedrock: UDP 19132 | Java: TCP 25565"
# Start the Xbox broadcaster alongside the server (own process, auto-restarts).
# It pings Geyser on 127.0.0.1:19132, so it must share this host with the server.
if [ "${MCXBOXBROADCAST:-on}" != "off" ] && [ -x ./mcxboxbroadcast.sh ]; then
  nohup ./mcxboxbroadcast.sh >> mcxboxbroadcast.log 2>&1 &
  echo "[SodiumPvP] MCXboxBroadcast standalone starting in background (log: mcxboxbroadcast.log)"
fi
cd "$DIR"
exec "$JAVA" -Xms"$MEMORY" -Xmx"$MEMORY" -XX:+UseG1GC -XX:+ParallelRefProcEnabled \
  -XX:MaxGCPauseMillis=200 -jar paper.jar nogui
