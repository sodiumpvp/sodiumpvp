#!/bin/sh
# 24/7 watchdog for bare-metal hosts: restarts the server if it exits/crashes.
# Usage: ./watchdog.sh [memory]     e.g. ./watchdog.sh 4G
# Stop cleanly with Ctrl+C or by touching ./stop-watchdog (finished match/state is saved by Paper on shutdown).
set -u
cd "$(dirname "$0")"
MEMORY="${1:-2G}"
# Xbox broadcast runs as its own always-on process next to the server.
./mcxboxbroadcast.sh > mcxboxbroadcast.log 2>&1 &
MCXBOX_WATCHDOG_PID=$!
cleanup() { touch mcxboxbroadcast/stop-mcxbox 2>/dev/null || true; kill $MCXBOX_WATCHDOG_PID 2>/dev/null || true; }
trap cleanup INT TERM EXIT
while [ ! -f stop-watchdog ]; do
  ./start.sh "$MEMORY"
  echo "[watchdog] server exited (code $?). Restarting in 10s — create ./stop-watchdog to stop for good."
  sleep 10
done
rm -f stop-watchdog
echo "[watchdog] stopped."
