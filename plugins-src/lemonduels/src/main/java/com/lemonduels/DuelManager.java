package com.lemonduels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Challenge, queue and match lifecycle. One active match per player. */
final class DuelManager {
    enum Phase { COUNTDOWN, FIGHTING }

    static final class Match {
        final UUID a, b; final String kit; Phase phase = Phase.COUNTDOWN;
        final Kits.Snapshot snapA, snapB;
        Match(UUID a, UUID b, String kit, Kits.Snapshot sa, Kits.Snapshot sb) {
            this.a = a; this.b = b; this.kit = kit; snapA = sa; snapB = sb;
        }
    }

    record Challenge(UUID from, String kit, long expiresAt) {}

    private final LemonDuels plugin;
    private final Map<UUID, Match> matches = new HashMap<>();      // player -> match (both sides)
    private final Map<UUID, Challenge> challenges = new HashMap<>(); // target -> challenge
    private final Map<String, UUID> queue = new HashMap<>();       // kit -> waiting player

    DuelManager(LemonDuels plugin) { this.plugin = plugin; }

    // ---------- locations ----------
    private Location loc(String key) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection(key);
        if (s == null) return null;
        var w = Bukkit.getWorld(s.getString("world", "world"));
        return w == null ? null : new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    Location lobby() {
        Location l = loc("lobby");
        return l != null ? l : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    boolean arenaReady() { return loc("arena.one") != null && loc("arena.two") != null; }

    void saveLocation(String key, Location l) {
        String p = key + ".";
        plugin.getConfig().set(p + "world", l.getWorld().getName());
        plugin.getConfig().set(p + "x", l.getX()); plugin.getConfig().set(p + "y", l.getY());
        plugin.getConfig().set(p + "z", l.getZ());
        plugin.getConfig().set(p + "yaw", l.getYaw()); plugin.getConfig().set(p + "pitch", l.getPitch());
        plugin.saveConfig();
    }

    // ---------- challenges & queue ----------
    boolean inMatch(Player p) { return matches.containsKey(p.getUniqueId()); }
    Match matchOf(Player p) { return matches.get(p.getUniqueId()); }

    void challenge(Player from, Player target, String kit) {
        if (from == target) { LemonDuels.msg(from, "You cannot duel yourself."); return; }
        if (inMatch(from) || inMatch(target)) { LemonDuels.msg(from, "Someone is already in a duel."); return; }
        challenges.put(target.getUniqueId(), new Challenge(from.getUniqueId(), kit, System.currentTimeMillis()
                + plugin.getConfig().getInt("challenge-timeout-seconds", 30) * 1000L));
        LemonDuels.msg(target, from.getName() + " challenged you to a duel (" + Kits.display(plugin, kit) + ")! "
                + "Type /duel accept or /duel deny.");
        LemonDuels.msg(from, "Challenge sent to " + target.getName() + " (" + Kits.display(plugin, kit) + ").");
    }

    Challenge pending(Player target) {
        Challenge c = challenges.get(target.getUniqueId());
        if (c != null && System.currentTimeMillis() > c.expiresAt()) { challenges.remove(target.getUniqueId()); return null; }
        return c;
    }

    void deny(Player target) {
        Challenge c = pending(target);
        challenges.remove(target.getUniqueId());
        if (c == null) { LemonDuels.msg(target, "No pending challenge."); return; }
        Player from = Bukkit.getPlayer(c.from());
        LemonDuels.msg(target, "Challenge denied.");
        if (from != null) LemonDuels.msg(from, target.getName() + " denied your duel challenge.");
    }

    void queue(Player p, String kit) {
        if (inMatch(p)) { LemonDuels.msg(p, "You are already in a duel. /duel leave to exit."); return; }
        UUID waiting = queue.get(kit);
        Player opp = waiting == null ? null : Bukkit.getPlayer(waiting);
        if (opp != null && opp != p && !inMatch(opp)) {
            queue.remove(kit);
            LemonDuels.msg(p, "Match found! Fighting " + opp.getName() + " (" + Kits.display(plugin, kit) + ").");
            LemonDuels.msg(opp, "Match found! Fighting " + p.getName() + ".");
            startMatch(opp, p, kit);
        } else {
            queue.put(kit, p.getUniqueId());
            LemonDuels.msg(p, "Queued for a " + Kits.display(plugin, kit) + " duel. Waiting for an opponent…");
        }
    }

    void dequeue(Player p) { queue.values().removeIf(id -> id.equals(p.getUniqueId())); }

    // ---------- matches ----------
    void startMatch(Player a, Player b, String kit) {
        if (!arenaReady()) {
            String hint = "Arena not set up yet. An admin must run /duel admin buildarena (or /duel admin setarena1/setarena2).";
            LemonDuels.msg(a, hint); LemonDuels.msg(b, hint);
            plugin.getLogger().warning("Duel started without arena spawns for " + kit);
            return;
        }
        Match m = new Match(a.getUniqueId(), b.getUniqueId(), kit,
                Kits.Snapshot.capture(a), Kits.Snapshot.capture(b));
        matches.put(a.getUniqueId(), m); matches.put(b.getUniqueId(), m);
        a.teleport(loc("arena.one")); b.teleport(loc("arena.two"));
        Kits.apply(plugin, a, kit); Kits.apply(plugin, b, kit);
        int secs = plugin.getConfig().getInt("countdown-seconds", 3);
        LemonDuels.msg(a, "Fight starts in " + secs + "s vs " + b.getName() + " (" + Kits.display(plugin, kit) + ")");
        LemonDuels.msg(b, "Fight starts in " + secs + "s vs " + a.getName() + " (" + Kits.display(plugin, kit) + ")");
        new BukkitRunnable() {
            int left = secs;
            public void run() {
                Player pa = Bukkit.getPlayer(m.a), pb = Bukkit.getPlayer(m.b);
                if (pa == null || pb == null || !matches.containsKey(m.a)) { cancel(); return; }
                if (left <= 0) {
                    m.phase = Phase.FIGHTING;
                    title(pa, "FIGHT!", NamedTextColor.RED); title(pb, "FIGHT!", NamedTextColor.RED);
                    LemonDuels.msg(pa, "Fight!"); LemonDuels.msg(pb, "Fight!");
                    cancel(); return;
                }
                String s = String.valueOf(left);
                title(pa, s, NamedTextColor.YELLOW); title(pb, s, NamedTextColor.YELLOW);
                left--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void title(Player p, String text, NamedTextColor color) {
        p.showTitle(Title.title(Component.text(text, color), Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofMillis(700), Duration.ZERO)));
    }

    void endMatch(Player winner, Player loser, String reason) {
        Match m = matches.get(winner.getUniqueId());
        if (m == null) return;
        matches.remove(m.a); matches.remove(m.b);
        challenges.values().removeIf(c -> c.from().equals(m.a) || c.from().equals(m.b));
        plugin.stats.recordWin(winner, loser);
        for (Player p : new Player[]{winner, loser}) {
            if (p == null || !p.isOnline()) continue;
            (p.getUniqueId().equals(m.a) ? m.snapA : m.snapB).restore(p);
            p.teleport(lobby());
            p.setHealth(p.getMaxHealth());
        }
        LemonDuels.msg(winner, "You won the duel vs " + loser.getName() + "! " + reason);
        LemonDuels.msg(loser, "You lost the duel vs " + winner.getName() + ". " + reason);
        Bukkit.broadcast(Component.text("⚔ " + winner.getName() + " defeated " + loser.getName()
                + " in a " + Kits.display(plugin, m.kit) + " duel!", NamedTextColor.GOLD));
        title(winner, "VICTORY", NamedTextColor.GREEN);
    }

    void forfeit(Player p) {
        Match m = matchOf(p);
        if (m == null) { LemonDuels.msg(p, "You are not in a duel."); return; }
        Player opp = Bukkit.getPlayer(p.getUniqueId().equals(m.a) ? m.b : m.a);
        if (opp == null) { // opponent already offline: just clean up
            matches.remove(m.a); matches.remove(m.b);
            ((p.getUniqueId().equals(m.a)) ? m.snapA : m.snapB).restore(p);
            p.teleport(lobby());
            return;
        }
        endMatch(opp, p, "(" + p.getName() + " left the duel)");
    }

    void onQuit(Player p) {
        dequeue(p);
        challenges.remove(p.getUniqueId());
        Match m = matchOf(p);
        if (m != null) forfeit(p);
    }

    void cleanupOnDisable() {
        for (Match m : new java.util.HashSet<>(matches.values())) {
            Player a = Bukkit.getPlayer(m.a), b = Bukkit.getPlayer(m.b);
            if (a != null) { m.snapA.restore(a); a.teleport(lobby()); }
            if (b != null) { m.snapB.restore(b); b.teleport(lobby()); }
        }
        matches.clear();
    }
}
