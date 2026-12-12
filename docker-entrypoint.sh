#!/bin/sh
set -e
cd /data
mkdir -p plugins cache logs

# First run only: seed config from the image, then never overwrite user files.
[ -f server.properties ] || cp /opt/server.properties server.properties
[ -f eula.txt ] || printf 'eula=%s\n' "${EULA:-false}" > eula.txt
if grep -q '^eula=false' eula.txt && [ "${EULA:-false}" = "true" ]; then
  sed -i 's/^eula=false/eula=true/' eula.txt
fi
# The ./server volume hides the image's /data, so seed plugins from /opt on
# first run only (later runs keep whatever you put in ./server/plugins).
for jar in /opt/plugins/*.jar; do
  [ -f "plugins/$(basename "$jar")" ] || cp "$jar" plugins/
done
mkdir -p plugins/Geyser-Spigot
[ -f plugins/Geyser-Spigot/config.yml ] || cp /opt/geyser-config.yml plugins/Geyser-Spigot/config.yml
# MCXboxBroadcast standalone runs as its own compose service (see Dockerfile
# stage `mcxboxbroadcast`); nothing to seed into the Paper plugins folder.
exec "$@"
