package com.lemonduels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SodiumPvP 🎄 — Christmas-themed duels for Paper 26.3 + GeyserMC.
 * Java and Bedrock players share the same lobby, hotbar menus, kits and arenas.
 */
public final class LemonDuels extends JavaPlugin implements Listener {
    static final String ADMIN_PERM = "sodiumpvp.admin";
    static NamespacedKey ITEM_TAG, KIT_TAG;

    DuelManager duels;
    Stats stats;
    Settings settings;
    Arenas arenas;
    Gui gui;
    AdminGui adminGui;
    Tournaments tournaments;

    @Override public void onEnable() {
        ITEM_TAG = new NamespacedKey(this, "item_id");
        KIT_TAG = new NamespacedKey(this, "kit_id");
        saveDefaultConfig();
        stats = new Stats(this);
        settings = new Settings(this);
        arenas = new Arenas(this);
        duels = new DuelManager(this);
        gui = new Gui(this);
        adminGui = new AdminGui(this);
        tournaments = new Tournaments(this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(gui, this);
        pm.registerEvents(adminGui, this);
        for (String cmd : List.of("duel", "spawn", "setspawn", "sodiumadmin", "ffa", "duels", "tournament", "tournaments"))
            if (getCommand(cmd) != null) getCommand(cmd).setExecutor(this);

        getLogger().info("SodiumPvP enabled 🎄 Arenas: " + arenas.all().size() + " | Arena ready: " + duels.arenaReady());
        if (!duels.arenaReady()) {
            // First run: build the Christmas spawn + a themed arena per kit at world spawn.
            getServer().getScheduler().runTaskLater(this, () -> {
                if (!duels.arenaReady()) arenas.buildStarterPack(() -> getLogger().info("SodiumPvP starter pack built 🎄"));
            }, 40L);
        }
        tournaments.start();
        // Scoreboard + lobby snow refresher, once a second.
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (settings.get(p, Settings.Option.SCOREBOARD)) refreshScoreboard(p);
                if (settings.get(p, Settings.Option.SNOW) && !duels.busy(p) && getConfig().getBoolean("christmas.enabled", true))
                    spawnSnow(p);
            }
        }, 20L, 20L);
    }

    @Override public void onDisable() {
        if (duels != null) duels.cleanupOnDisable();
    }

    static boolean msg(Player p, String text) {
        p.sendMessage(Component.text("🎄 SodiumPvP ", NamedTextColor.RED).append(Component.text(text, NamedTextColor.WHITE)));
        return true;
    }

    private static void msgRaw(CommandSender s, String text) { s.sendMessage(Component.text(text)); }

    void giveHotbar(Player p) { if (!duels.busy(p) && !duels.queued(p)) gui.giveHotbar(p); }
    void giveHotbarIfLobby(Player p) { if (!duels.busy(p)) { gui.giveHotbar(p); } }
    void giveQueueItem(Player p) {
        var item = new org.bukkit.inventory.ItemStack(Material.BARRIER);
        var meta = item.getItemMeta();
        meta.displayName(Component.text("Leave Queue", NamedTextColor.RED));
        meta.getPersistentDataContainer().set(ITEM_TAG, PersistentDataType.STRING, "leave-queue");
        item.setItemMeta(meta);
        p.getInventory().setItem(8, item);
    }

    private void spawnSnow(Player p) {
        Location l = p.getLocation();
        p.spawnParticle(org.bukkit.Particle.SNOWFLAKE, l.getX(), l.getY() + 3, l.getZ(), 3, 1.5, 0.5, 1.5, 0.02);
    }

    void refreshScoreboard(Player p) {
        var board = p.getScoreboard();
        Objective obj = board.getObjective("sodiumpvp");
        if (obj == null) {
            obj = board.registerNewObjective("sodiumpvp", "dummy", Component.text("🎄 SodiumPvP", NamedTextColor.RED));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        // Clear previous lines by resetting entries we may have set.
        for (String entry : new ArrayList<>(board.getEntries())) board.resetScores(entry);
        String mode = tournaments.inActiveMatch(p) ? "🏆 Tournament!"
                : duels.inMatch(p) ? "In Duel (" + duels.matchOf(p).kit + ")"
                : duels.inFfa(p) ? "FFA (" + duels.ffaKit(p) + ")"
                : duels.queued(p) ? "In Queue…" : "Lobby";
        String[] lines = {
                "§c§l🎄 SodiumPvP",
                "",
                "§f" + p.getName(),
                "§7Mode: §e" + mode,
                "§7ELO: §b" + stats.elo(p),
                "§7Rank: §d" + stats.rankTitle(stats.elo(p)),
                "§7Coins: §6" + stats.coins(p),
                "§7Wins: §a" + stats.get(p.getUniqueId(), "wins", 0),
                "§7Streak: §e" + stats.get(p.getUniqueId(), "streak", 0),
                tournamentScoreboardLine()
        };
        for (int i = 0; i < lines.length; i++) {
            var score = obj.getScore(lines[i]);
            score.setScore(lines.length - i);
        }
        p.setScoreboard(board);
    }

    private String tournamentScoreboardLine() {
        if (tournaments.byId.isEmpty()) return "§7🏆 No tournaments";
        StringBuilder sb = new StringBuilder("§7🏆 ");
        boolean first = true;
        for (Tournaments.T t : tournaments.byId.values()) {
            if (!first) sb.append(" §8| ");
            first = false;
            long left = Math.max(0, (t.endsAt - System.currentTimeMillis()) / 1000);
            sb.append(switch (t.phase) {
                case REGISTRATION -> t.display.replace(" Tournament", "") + ": " + t.entrants.size() + "/" + getConfig().getInt("tournaments.bracket-size", 8) + " · " + left + "s";
                case RUNNING -> t.display.replace(" Tournament", "") + ": " + t.roundLabel;
                case FINISHED -> t.display.replace(" Tournament", "") + ": 🏆 " + (t.champion == null ? "?" : org.bukkit.Bukkit.getOfflinePlayer(t.champion).getName());
            });
        }
        String line = sb.toString();
        return line.length() > 48 ? line.substring(0, 48) : line;
    }

    // ---------------- commands ----------------
    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        return switch (cmd.getName().toLowerCase()) {
            case "spawn" -> player(sender).map(p -> { duels.dequeue(p); duels.leaveFfa(p, true); p.teleport(duels.lobby()); giveHotbarIfLobby(p); msg(p, "Teleported to lobby."); return true; }).orElse(false);
            case "setspawn" -> {
                var p = player(sender); if (p.isEmpty()) yield false;
                duels.saveLocation("lobby", p.get().getLocation());
                msg(p.get(), "Lobby spawn set here.");
                yield true;
            }
            case "sodiumadmin" -> sodiumAdmin(sender, args);
            case "ffa" -> ffaCommand(sender, args);
            case "tournament", "tournaments" -> tournamentCommand(sender, args);
            case "duel", "duels" -> duel(sender, args);
            default -> false;
        };
    }

    private java.util.Optional<Player> player(CommandSender s) {
        if (s instanceof Player p) return java.util.Optional.of(p);
        msgRaw(s, "Only players can use this command."); return java.util.Optional.empty();
    }

    private boolean sodiumAdmin(CommandSender sender, String[] args) {
        var opt = player(sender); if (opt.isEmpty()) return true;
        Player p = opt.get();
        // Operator check first, as requested: OPs (or the sodiumpvp.admin permission) pass.
        if (!(p.isOp() || p.hasPermission(ADMIN_PERM))) {
            msg(p, "⛔ /sodiumadmin is for server operators only.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("buildpack")) {
            msg(p, "Building Christmas spawn + kit arenas…");
            arenas.buildStarterPack(() -> msg(p, "Starter pack built! 🎄"));
            return true;
        }
        adminGui.openMain(p);
        return true;
    }

    private boolean ffaCommand(CommandSender sender, String[] args) {
        var opt = player(sender); if (opt.isEmpty()) return true;
        Player p = opt.get();
        if (args.length == 0) { gui.openFfaMenu(p); return true; }
        String sub = args[0].toLowerCase();
        if (sub.equals("leave")) { duels.leaveFfa(p, false); return true; }
        if (Kits.enabled(this, sub)) { duels.joinFfa(p, sub); return true; }
        msg(p, "Usage: /ffa [kit|leave] — kits: " + String.join(", ", Kits.enabledNames(this)));
        return true;
    }

    private boolean duel(CommandSender sender, String[] args) {
        var opt = player(sender); if (opt.isEmpty()) return true;
        Player p = opt.get();
        if (args.length == 0) { help(p); return true; }
        String sub = args[0].toLowerCase();

        if (sub.equals("admin")) {
            if (!adminGui.isAdmin(p)) { msg(p, "⛔ Operators only (/sodiumadmin)."); return true; }
            adminGui.openMain(p);
            return true;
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
                    else { duels.dequeue(from); duels.dequeue(p); duels.startMatch(from, p, c.kit(), c.mode()); }
                }
            }
            case "deny" -> duels.deny(p);
            case "leave" -> duels.forfeit(p);
            case "kits" -> msg(p, "Kits: " + String.join(", ", Kits.enabledNames(this)) + " — /duel <player> [kit] or use the hotbar menus.");
            case "queue" -> queueCmd(p, args, DuelManager.Mode.UNRANKED);
            case "ranked" -> queueCmd(p, args, DuelManager.Mode.RANKED);
            case "unranked" -> queueCmd(p, args, DuelManager.Mode.UNRANKED);
            case "stats" -> {
                Player t = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : p;
                if (t != null) gui.openStats(p, t.getUniqueId(), t.getName());
                else msg(p, stats.summary(p.getUniqueId(), p.getName()));
            }
            case "top" -> stats.leaderboard(10).forEach(line -> msg(p, line));
            default -> {
                Player target = Bukkit.getPlayerExact(args[0]);
                String kit = args.length > 1 ? args[1].toLowerCase() : defaultKit();
                DuelManager.Mode mode = DuelManager.Mode.UNRANKED;
                if (args.length > 2 && args[2].equalsIgnoreCase("ranked")) mode = DuelManager.Mode.RANKED;
                if (target == null) msg(p, "Player '" + args[0] + "' not found online.");
                else if (!Kits.enabled(this, kit)) msg(p, "Unknown/disabled kit '" + kit + "'. Kits: " + String.join(", ", Kits.enabledNames(this)));
                else duels.challenge(p, target, kit, mode);
            }
        }
        return true;
    }

    private boolean queueCmd(Player p, String[] args, DuelManager.Mode mode) {
        String kit = args.length > 1 ? args[1].toLowerCase() : defaultKit();
        if (!Kits.enabled(this, kit)) msg(p, "Unknown/disabled kit '" + kit + "'. Kits: " + String.join(", ", Kits.enabledNames(this)));
        else duels.queue(p, kit, mode);
        return true;
    }

    private String defaultKit() {
        var names = Kits.enabledNames(this);
        String def = getConfig().getString("default-kit", names.isEmpty() ? "sword" : names.get(0));
        return Kits.enabled(this, def) ? def : (names.isEmpty() ? def : names.get(0));
    }

    private boolean tournamentCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        if (args.length == 0 || args[0].equalsIgnoreCase("list") || args[0].equalsIgnoreCase("status")) {
            if (tournaments.byId.isEmpty()) { msg(p, "No tournaments enabled (config.yml → tournaments)."); return true; }
            msg(p, "--- 🏆 24/7 Tournaments ---");
            for (Tournaments.T t : tournaments.byId.values()) {
                boolean in = t.entrants.contains(p.getUniqueId());
                msg(p, (in ? "§a▶ " : "§7• ") + tournaments.statusLine(t) + (in ? " (you're in!)" : ""));
            }
            msg(p, "/tournament join [sword|smp] — enter/leave · /tournament leave [id] — leave · runs 24/7, new bracket every cycle!");
            if (adminGui.isAdmin(p)) msg(p, "Admin: /tournament start <id> · /tournament cancel <id>");
            return true;
        }
        String sub = args[0].toLowerCase();
        if (sub.equals("join")) {
            String id = args.length > 1 ? args[1].toLowerCase()
                    : tournaments.byId.size() == 1 ? tournaments.byId.keySet().iterator().next() : null;
            if (id == null) { msg(p, "Usage: /tournament join <" + String.join("|", tournaments.byId.keySet()) + ">"); return true; }
            tournaments.toggleJoin(p, id);
            return true;
        }
        if (sub.equals("leave")) {
            String id = args.length > 1 ? args[1].toLowerCase() : null;
            if (id != null) tournaments.toggleJoin(p, id);
            else for (String tid : new ArrayList<>(tournaments.byId.keySet())) tournaments.toggleJoin(p, tid);
            return true;
        }
        if ((sub.equals("start") || sub.equals("cancel")) && adminGui.isAdmin(p)) {
            if (args.length < 2) { msg(p, "Usage: /tournament " + sub + " <" + String.join("|", tournaments.byId.keySet()) + ">"); return true; }
            if (sub.equals("start")) { tournaments.forceStart(args[1].toLowerCase()); msg(p, "Force-start requested for " + args[1] + "."); }
            else { tournaments.cancel(args[1].toLowerCase()); msg(p, "Cancelled " + args[1] + " — registration reopened."); }
            return true;
        }
        msg(p, "Usage: /tournament [list|join <id>|leave [id]] — or use the Tournaments hotbar item (Beacon).");
        return true;
    }

    private void help(Player p) {
        msg(p, "--- 🎄 SodiumPvP Duels ---");
        msg(p, "Hotbar: Unranked / Ranked / Tournaments 🏆 / FFA / Stats / Settings");
        msg(p, "/tournament [join sword|smp] - enter the 24/7 tournaments");
        msg(p, "/duel <player> [kit] [ranked] - challenge a player");
        msg(p, "/duel accept | /duel deny - respond to a challenge");
        msg(p, "/duel queue [kit] | /duel ranked [kit] - auto-match");
        msg(p, "/duel leave - leave duel/queue");
        msg(p, "/ffa [kit] - free-for-all arenas");
        msg(p, "/duel kits - list kits (" + String.join(", ", Kits.enabledNames(this)) + ")");
        msg(p, "/duel stats [player] - stats GUI | /duel top - leaderboard");
        msg(p, "/spawn - back to lobby");
        if (adminGui.isAdmin(p)) msg(p, "Admin: /sodiumadmin opens the admin panel 🎄");
    }

    @Override public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] args) {
        String name = c.getName().toLowerCase();
        if (name.equals("ffa")) {
            if (args.length == 1) {
                var pool = new ArrayList<>(Kits.enabledNames(this)); pool.add("leave");
                return pool.stream().filter(x -> x.startsWith(args[0].toLowerCase())).toList();
            }
            return Collections.emptyList();
        }
        if (name.equals("tournament") || name.equals("tournaments")) {
            if (args.length == 1) {
                var out = new ArrayList<>(List.of("list", "join", "leave"));
                if (s.hasPermission(ADMIN_PERM)) { out.add("start"); out.add("cancel"); }
                return out.stream().filter(x -> x.startsWith(args[0].toLowerCase())).toList();
            }
            if (args.length == 2) {
                var out = new ArrayList<>(tournaments.byId.keySet());
                return out.stream().filter(x -> x.startsWith(args[1].toLowerCase())).toList();
            }
            return Collections.emptyList();
        }
        if (!name.equals("duel") && !name.equals("duels")) return Collections.emptyList();
        if (args.length == 1) {
            List<String> out = new ArrayList<>(List.of("accept", "deny", "queue", "ranked", "unranked", "kits", "stats", "top", "leave", "help"));
            if (s.hasPermission(ADMIN_PERM)) out.add("admin");
            Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            return out.stream().filter(x -> x.toLowerCase().startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length == 2) {
            if (args[0].equalsIgnoreCase("queue") || args[0].equalsIgnoreCase("ranked") || args[0].equalsIgnoreCase("unranked"))
                return Kits.enabledNames(this).stream().filter(x -> x.startsWith(args[1].toLowerCase())).toList();
            if (args[0].equalsIgnoreCase("admin"))
                return List.of("buildpack").stream().filter(x -> x.startsWith(args[1].toLowerCase())).toList();
        }
        if (args.length == 2 || (args.length == 3 && args[0].equalsIgnoreCase("duel")))
            return Kits.enabledNames(this).stream().filter(x -> x.startsWith(args[args.length - 1].toLowerCase())).toList();
        return Collections.emptyList();
    }

    // ---------------- events ----------------
    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        stats.touch(p);
        e.joinMessage(Component.text("🎄 " + p.getName() + " joined SodiumPvP!", NamedTextColor.GREEN));
        p.sendPlayerListHeaderAndFooter(
                Component.text("🎄 SodiumPvP", NamedTextColor.RED),
                Component.text(getConfig().getBoolean("christmas.enabled", true) ? "Happy Holidays! 🎅 Java + Bedrock Duels" : "Java + Bedrock Duels", NamedTextColor.GRAY));
        // Spawn into the lobby with the hotbar (unless mid-match on rejoin).
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            if (!duels.busy(p)) {
                p.teleport(duels.lobby());
                giveHotbarIfLobby(p);
            }
            msg(p, "Welcome to SodiumPvP 🎄 Use the hotbar to play!");
            if (adminGui.isAdmin(p)) msg(p, "You are an operator — /sodiumadmin opens your admin panel.");
        }, 5L);
    }

    @EventHandler public void onDeath(PlayerDeathEvent e) {
        var p = e.getEntity();
        var m = duels.matchOf(p);
        if (m != null) {
            if (m.phase == DuelManager.Phase.COUNTDOWN) return;
            e.setKeepInventory(true); e.getDrops().clear();
            Player winner = Bukkit.getPlayer(p.getUniqueId().equals(m.a) ? m.b : m.a);
            e.deathMessage(Component.text(p.getName() + " was defeated in a duel!"));
            Bukkit.getScheduler().runTask(this, () -> {
                try { p.spigot().respawn(); } catch (Exception ignored) {}
                if (winner != null && winner.isOnline()) duels.endMatch(winner, p, "");
                else duels.forfeit(p);
            });
            return;
        }
        if (duels.inFfa(p)) {
            e.setKeepInventory(true); e.getDrops().clear();
            Player killer = p.getKiller();
            if (killer != null && killer != p && duels.inFfa(killer)) {
                stats.recordFfaKill(killer, p);
                msg(killer, "FFA kill! +" + getConfig().getInt("coins-ffa-kill", 10) + " coins ⛏");
            } else {
                stats.recordFfaKill(null, p);
            }
            e.deathMessage(Component.text("☠ " + p.getName() + (killer != null ? " was eliminated by " + killer.getName() : " died") + " in FFA"));
            Bukkit.getScheduler().runTask(this, () -> {
                try { p.spigot().respawn(); } catch (Exception ignored) {}
                duels.respawnFfa(p);
            });
        }
    }

    @EventHandler public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            var m = duels.matchOf(p);
            if (m != null && m.phase == DuelManager.Phase.COUNTDOWN) e.setCancelled(true);
            if (m == null && !duels.inFfa(p) && e.getCause() == EntityDamageEvent.DamageCause.FALL && p.getLocation().equals(duels.lobby())) e.setCancelled(true);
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

    @EventHandler public void onQuit(PlayerQuitEvent e) { tournaments.onQuit(e.getPlayer()); duels.onQuit(e.getPlayer()); }
}
