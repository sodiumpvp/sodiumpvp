package com.lemonduels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * LemonDuels — 1v1 duels for Paper 26.3 servers running GeyserMC,
 * so Java and Bedrock players fight in the same arena with the same kits.
 */
public final class LemonDuels extends JavaPlugin implements Listener {
    DuelManager duels;
    Stats stats;

    @Override public void onEnable() {
        saveDefaultConfig();
        stats = new Stats(this);
        duels = new DuelManager(this);
        getServer().getPluginManager().registerEvents(this, this);
        if (getCommand("duel") != null) getCommand("duel").setExecutor(this);
        if (getCommand("spawn") != null) getCommand("spawn").setExecutor(this);
        if (getCommand("setspawn") != null) getCommand("setspawn").setExecutor(this);
        getLogger().info("LemonDuels enabled. Arena ready: " + duels.arenaReady());
        if (!duels.arenaReady()) {
            // First run: build the arena at world spawn so the server is playable immediately.
            getServer().getScheduler().runTaskLater(this, () -> {
                if (!duels.arenaReady()) {
                    buildArenaAt(Bukkit.getWorlds().get(0).getSpawnLocation());
                }
            }, 20L);
        }
    }

    @Override public void onDisable() {
        if (duels != null) duels.cleanupOnDisable();
    }

    static boolean msg(Player p, String text) {
        p.sendMessage(Component.text("[Duel] ", NamedTextColor.GOLD).append(Component.text(text, NamedTextColor.WHITE)));
        return true;
    }

    private static void msgRaw(CommandSender s, String text) {
        s.sendMessage(Component.text(text));
    }

    // ---------------- commands ----------------
    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        return switch (cmd.getName().toLowerCase()) {
            case "spawn" -> player(sender).map(p -> { p.teleport(duels.lobby()); msg(p, "Teleported to lobby."); return true; }).orElse(false);
            case "setspawn" -> {
                var p = player(sender); if (p.isEmpty()) yield false;
                duels.saveLocation("lobby", p.get().getLocation());
                msg(p.get(), "Lobby spawn set here.");
                yield true;
            }
            case "duel" -> duel(sender, args);
            default -> false;
        };
    }

    private java.util.Optional<Player> player(CommandSender s) {
        if (s instanceof Player p) return java.util.Optional.of(p);
        msgRaw(s, "Only players can use this command."); return java.util.Optional.empty();
    }

    private boolean duel(CommandSender sender, String[] args) {
        var opt = player(sender); if (opt.isEmpty()) return true;
        Player p = opt.get();
        if (args.length == 0) { help(p); return true; }
        String sub = args[0].toLowerCase();

        if (sub.equals("admin")) {
            if (!sender.hasPermission("lemonduels.admin")) { LemonDuels.msg(p, "No permission (lemonduels.admin)."); return true; }
            return admin(p, args);
        }
        stats.touch(p);
        switch (sub) {
            case "help" -> help(p);
            case "accept" -> {
                var c = duels.pending(p);
                if (c == null) msg(p, "No pending challenge.");
                else {
                    var from = Bukkit.getPlayer(c.from());
                    if (from == null || !from.isOnline()) msg(p, "Challenger went offline.");
                    else { duels.dequeue(from); duels.dequeue(p); duels.startMatch(from, p, c.kit()); }
                }
            }
            case "deny" -> duels.deny(p);
            case "leave" -> duels.forfeit(p);
            case "kits" -> msg(p, "Kits: " + String.join(", ", Kits.names(this)) + " — /duel <player> [kit] or /duel queue [kit]");
            case "queue" -> {
                String kit = args.length > 1 ? args[1].toLowerCase() : defaultKit();
                if (!Kits.exists(this, kit)) msg(p, "Unknown kit '" + kit + "'. Kits: " + String.join(", ", Kits.names(this)));
                else duels.queue(p, kit);
            }
            case "stats" -> {
                Player t = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : p;
                msg(p, t == null ? "Player not found." : stats.summary(t.getUniqueId(), t.getName()));
            }
            case "top" -> stats.leaderboard(10).forEach(line -> msg(p, line));
            default -> { // /duel <player> [kit]
                Player target = Bukkit.getPlayerExact(args[0]);
                String kit = args.length > 1 ? args[1].toLowerCase() : defaultKit();
                if (target == null) msg(p, "Player '" + args[0] + "' not found online.");
                else if (!Kits.exists(this, kit)) msg(p, "Unknown kit '" + kit + "'. Kits: " + String.join(", ", Kits.names(this)));
                else duels.challenge(p, target, kit);
            }
        }
        return true;
    }

    private String defaultKit() {
        var names = Kits.names(this);
        return getConfig().getString("default-kit", names.isEmpty() ? "sword" : names.get(0));
    }

    private boolean admin(Player p, String[] args) {
        if (args.length < 2) { msg(p, "Usage: /duel admin <setlobby|setarena1|setarena2|buildarena|reload>"); return true; }
        switch (args[1].toLowerCase()) {
            case "setlobby" -> { duels.saveLocation("lobby", p.getLocation()); msg(p, "Lobby set here."); }
            case "setarena1" -> { duels.saveLocation("arena.one", p.getLocation()); msg(p, "Arena spawn 1 set here."); }
            case "setarena2" -> { duels.saveLocation("arena.two", p.getLocation()); msg(p, "Arena spawn 2 set here."); }
            case "reload" -> { reloadConfig(); msg(p, "Config reloaded."); }
            case "buildarena" -> buildArena(p);
            default -> msg(p, "Unknown admin action. Use setlobby|setarena1|setarena2|buildarena|reload");
        }
        return true;
    }

    /** Builds a flat 41x41 duel platform centred on the admin and sets lobby + both spawns. */
    private void buildArena(Player p) { buildArenaAt(p.getLocation()); msg(p, "Arena built! Lobby + both spawns set. Players can duel now."); }

    private void buildArenaAt(Location c) {
        // Loading 41x41 blocks synchronously in unloaded chunks stalls the server
        // (Paper watchdog thread dump). Preload the chunks async, then build.
        org.bukkit.World w = c.getWorld();
        int cx = c.getBlockX(), cz = c.getBlockZ(), y = c.getBlockY() - 1;
        var futures = new java.util.ArrayList<java.util.concurrent.CompletableFuture<org.bukkit.Chunk>>();
        for (int x = cx - 20; x <= cx + 20; x += 16)
            for (int z = cz - 20; z <= cz + 20; z += 16)
                futures.add(w.getChunkAtAsync(x, z));
        java.util.concurrent.CompletableFuture.allOf(futures.toArray(new java.util.concurrent.CompletableFuture[0]))
            .thenAccept(v -> getServer().getScheduler().runTask(this, () -> {
                for (int x = cx - 20; x <= cx + 20; x++)
                    for (int z = cz - 20; z <= cz + 20; z++) {
                        w.getBlockAt(x, y, z).setType(Material.STONE_BRICKS);
                        w.getBlockAt(x, y + 1, z).setType(Material.AIR);
                    }
                Location lobby = new Location(w, cx + .5, y + 1, cz + .5);
                Location one = new Location(w, cx - 15 + .5, y + 1, cz + .5, 90f, 0f);
                Location two = new Location(w, cx + 15 + .5, y + 1, cz + .5, -90f, 0f);
                duels.saveLocation("lobby", lobby);
                duels.saveLocation("arena.one", one);
                duels.saveLocation("arena.two", two);
                getLogger().info("Built starter duel arena at world spawn. Move it anytime with /duel admin buildarena.");
            }));
    }

    private void help(Player p) {
        msg(p, "--- LemonDuels ---");
        msg(p, "/duel <player> [kit] - challenge a player");
        msg(p, "/duel accept | /duel deny - respond to a challenge");
        msg(p, "/duel queue [kit] - auto-match with a waiting player");
        msg(p, "/duel leave - forfeit your current duel");
        msg(p, "/duel kits - list kits (" + String.join(", ", Kits.names(this)) + ")");
        msg(p, "/duel stats [player] - win/loss/ELO stats");
        msg(p, "/duel top - leaderboard");
        msg(p, "/spawn - back to lobby");
        if (p.hasPermission("lemonduels.admin")) msg(p, "Admin: /duel admin buildarena|setlobby|setarena1|setarena2|reload");
    }

    @Override public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] args) {
        if (!c.getName().equalsIgnoreCase("duel")) return Collections.emptyList();
        if (args.length == 1) {
            List<String> out = new ArrayList<>(List.of("accept", "deny", "queue", "kits", "stats", "top", "leave", "help"));
            if (s.hasPermission("lemonduels.admin")) out.add("admin");
            Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            return out.stream().filter(x -> x.toLowerCase().startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("queue") || args[0].equalsIgnoreCase("admin"))) {
            List<String> pool = args[0].equalsIgnoreCase("admin")
                    ? List.of("buildarena", "setlobby", "setarena1", "setarena2", "reload") : Kits.names(this);
            return pool.stream().filter(x -> x.startsWith(args[1].toLowerCase())).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("duel")) return Kits.names(this);
        if (args.length == 2) return Kits.names(this).stream().filter(x -> x.startsWith(args[1].toLowerCase())).toList();
        return Collections.emptyList();
    }

    // ---------------- events ----------------
    @EventHandler public void onDeath(PlayerDeathEvent e) {
        var p = e.getEntity();
        var m = duels.matchOf(p);
        if (m == null) return;
        if (m.phase == DuelManager.Phase.COUNTDOWN) return;
        e.setKeepInventory(true); e.getDrops().clear();
        Player winner = Bukkit.getPlayer(p.getUniqueId().equals(m.a) ? m.b : m.a);
        e.deathMessage(Component.text(p.getName() + " was defeated in a duel!"));
        Bukkit.getScheduler().runTask(this, () -> {
            p.spigot().respawn();
            if (winner != null && winner.isOnline()) duels.endMatch(winner, p, "");
            else duels.forfeit(p);
        });
    }

    @EventHandler public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            var m = duels.matchOf(p);
            if (m != null && m.phase == DuelManager.Phase.COUNTDOWN) e.setCancelled(true);
            if (m == null && e.getCause() == EntityDamageEvent.DamageCause.FALL && p.getLocation().equals(duels.lobby())) e.setCancelled(true);
        }
    }

    @EventHandler public void onMove(PlayerMoveEvent e) {
        var m = duels.matchOf(e.getPlayer());
        if (m != null && m.phase == DuelManager.Phase.COUNTDOWN) {
            Location from = e.getFrom();
            if (from.getBlockX() != e.getTo().getBlockX() || from.getBlockZ() != e.getTo().getBlockZ())
                e.setTo(from);
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { duels.onQuit(e.getPlayer()); }
}
