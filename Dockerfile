# SodiumPvP - Minecraft Java (Paper) duels server + GeyserMC (Bedrock), single container.
# Geyser runs as a Paper plugin, so Java and Bedrock players share one world.
FROM eclipse-temurin:25-jre

# Pinned, verified builds (see README.md to update).
ARG PAPER_URL="https://fill-data.papermc.io/v1/objects/2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364/paper-26.3-273.jar"
ARG GEYSER_URL="https://download.geysermc.org/v2/projects/geyser/versions/2.12.2/builds/1333/downloads/spigot"
ARG FLOODGATE_URL="https://download.geysermc.org/v2/projects/floodgate/versions/2.2.5/builds/141/downloads/spigot"
ARG LUCKPERMS_URL="https://cdn.modrinth.com/data/Vebnzrzj/versions/kDV5uNjT/LuckPerms-Bukkit-5.5.95.jar"
ARG WORLDEDIT_URL="https://cdn.modrinth.com/data/1u6JkXh5/versions/YFnqiUlL/worldedit-bukkit-7.4.6.jar"
ARG VIAVERSION_URL="https://cdn.modrinth.com/data/P1OZGk5p/versions/pUWEudRB/ViaVersion-5.13.0.jar"
ARG MEMORY="2G"

WORKDIR /data
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /opt/plugins \
    && curl -fsSL -o /opt/paper.jar "$PAPER_URL" \
    && curl -fsSL -o /opt/plugins/Geyser-Spigot.jar "$GEYSER_URL" \
    && curl -fsSL -o /opt/plugins/floodgate-spigot.jar "$FLOODGATE_URL" \
    && curl -fsSL -o /opt/plugins/LuckPerms-Bukkit.jar "$LUCKPERMS_URL" \
    && curl -fsSL -o /opt/plugins/worldedit-bukkit.jar "$WORLDEDIT_URL" \
    && curl -fsSL -o /opt/plugins/ViaVersion.jar "$VIAVERSION_URL"

COPY server.properties /opt/server.properties
COPY geyser-config.yml /opt/geyser-config.yml
COPY plugins/SodiumPvP.jar /opt/plugins/SodiumPvP.jar
COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod +x /usr/local/bin/docker-entrypoint.sh

# Java (TCP) and Bedrock/Geyser (UDP)
EXPOSE 25565/tcp 19132/udp 19132/tcp
VOLUME ["/data"]

HEALTHCHECK --interval=30s --timeout=10s --start-period=120s --retries=3 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/25565' || exit 1
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
CMD ["sh", "-c", "exec java -Xms${MEMORY} -Xmx${MEMORY} -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -jar /opt/paper.jar nogui"]

# --- MCXboxBroadcast Standalone (Xbox Live broadcast, own always-on process) ---
# Built as a second image target (`docker compose` service `mcxboxbroadcast`).
# It must share the minecraft container's network namespace (see compose:
# network_mode: service:minecraft) so 127.0.0.1:19132 reaches Geyser.
FROM eclipse-temurin:25-jre AS mcxboxbroadcast
ARG MCXBOX_STANDALONE_URL="https://github.com/MCXboxBroadcast/Broadcaster/releases/download/167/MCXboxBroadcastStandalone.jar"
WORKDIR /opt/app
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL -o MCXboxBroadcastStandalone.jar "$MCXBOX_STANDALONE_URL"
COPY deploy/mcxboxbroadcast-config.yml /opt/app/config.example.yml
# Seed config on first run only (the /opt/app/config volume holds the live,
# customizable config + Xbox login tokens — never bake tokens into the image).
ENTRYPOINT ["sh", "-c", "mkdir -p config && { [ -f config/config.yml ] || cp config.example.yml config/config.yml; } && exec java -jar MCXboxBroadcastStandalone.jar"]
