#!/bin/sh
# MCXboxBroadcast Standalone launcher for SodiumPvP (Xbox Live broadcast).
# Runs as its OWN always-on process next to Paper+Geyser (not a Geyser
# extension) so the full upstream config in mcxboxbroadcast/config/config.yml
# is customizable. start.sh/watchdog.sh start this automatically; Docker runs
# it as the `mcxboxbroadcast` compose service.
#
# Usage: ./mcxboxbroadcast.sh
# Disable: MCXBOXBROADCAST=off ./start.sh   (or just don't run this script)
# Stop:    touch mcxboxbroadcast/stop-mcxbox
set -u
cd "$(dirname "$0")"
DIR=mcxboxbroadcast
mkdir -p "$DIR/config"

if [ "${MCXBOXBROADCAST:-on}" = "off" ]; then
  echo "[mcxboxbroadcast] MCXBOXBROADCAST=off, skipping Xbox broadcast."
  exit 0
fi

# Only one instance: if a previous launcher (start.sh, watchdog, systemd) is
# still running, don't start a second broadcaster against the same account.
if [ -f "$DIR/run.pid" ]; then
  oldpid="$(cat "$DIR/run.pid" 2>/dev/null || true)"
  if [ -n "${oldpid:-}" ] && kill -0 "$oldpid" 2>/dev/null; then
    echo "[mcxboxbroadcast] already running (pid $oldpid), not starting another."
    exit 0
  fi
fi
echo $$ > "$DIR/run.pid"
trap 'rm -f "$DIR/run.pid"' EXIT INT TERM

# Pinned standalone build 167 (sha256 verified upstream release asset).
JAR="$DIR/MCXboxBroadcastStandalone.jar"
URL="https://github.com/MCXboxBroadcast/Broadcaster/releases/download/167/MCXboxBroadcastStandalone.jar"
if [ ! -s "$JAR" ]; then
  echo "[mcxboxbroadcast] Downloading MCXboxBroadcast Standalone 167 ..."
  curl -fsSL -o "$JAR" "$URL" || wget -q -O "$JAR" "$URL"
fi

# First run only: seed the customizable config, then never overwrite it.
[ -f "$DIR/config/config.yml" ] || cp deploy/mcxboxbroadcast-config.yml "$DIR/config/config.yml"

# Java: prefer the JRE 25 that start.sh downloads, else system java.
if [ -x .jdk25/bin/java ]; then
  JAVA=.jdk25/bin/java
else
  JAVA="$(command -v java || true)"
fi
if [ -z "${JAVA:-}" ]; then
  echo "[mcxboxbroadcast] ERROR: no Java found. Run ./start.sh once (it installs JRE 25 into ./.jdk25) or install Java 21+."
  exit 1
fi
case "$JAVA" in
  /*) ;;
  */*) JAVA="$PWD/${JAVA#./}" ;;
  *) JAVA="$(command -v "$JAVA")" ;;
esac

cd "$DIR"
while [ ! -f stop-mcxbox ]; do
  echo "[mcxboxbroadcast] Starting standalone broadcaster (config: config/config.yml) ..."
  "$JAVA" -jar MCXboxBroadcastStandalone.jar
  echo "[mcxboxbroadcast] exited (code $?). Restarting in 10s — touch ./stop-mcxbox to stop for good."
  sleep 10
done
rm -f stop-mcxbox
echo "[mcxboxbroadcast] stopped."
