package com.lemonduels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 24/7 tournaments 🎄 Two always-on single-elimination brackets (Sword HT1 and
 * Diamond SMP HT1): registration opens → bracket runs → champion crowned →
 * the next cycle starts immediately. Loops forever while the server is up.
 * Players who go offline mid-bracket give their opponent a bye.
 */
final class Tournaments {
    enum Phase { REGISTRATION, RUNNING, FINISHED }

    static final class T {
        final String id, kit, display;
        Phase phase = Phase.REGISTRATION;
        final Set<UUID> entrants = new LinkedHashSet<>();
        final Deque<UUID[]> pending = new ArrayDeque<>();
        final List<UUID> roundWinners = new ArrayList<>();
        UUID[] activeMatch;
        String roundLabel = "";
        long endsAt;
        UUID champion, runnerUp, lastLoser;
        int lastAnnounceSec = -1;
        T(String id, String kit, String display) { this.id = id; this.kit = kit; this.display = display; }
    }

    private final LemonDuels plugin;
    final Map<String, T> byId = new LinkedHashMap<>();
    private int regSeconds, bracketSize, staggerDone;

    Tournaments(LemonDuels plugin) {
        this.plugin = plugin;
        var cfg = plugin.getConfig();
        regSeconds = Math.max(15, cfg.getInt("tournaments.registration-seconds", 90));
        bracketSize = Math.max(2, cfg.getInt("tournaments.bracket-size", 8));
        if (!cfg.getBoolean("tournaments.enabled", true)) return;
        for (String id : List.of("sword", "smp")) {
            if (!cfg.getBoolean("tournaments." + id + ".enabled", true)) continue;
            String kit = cfg.getString("tournaments." + id + ".kit", id);
            if (!Kits.enabled(plugin, kit)) continue;
            T t = new T(id, kit, cfg.getString("tournaments." + id + ".display", id));
            // Stagger the two tournaments so their finals don't collide.
            t.endsAt = System.currentTimeMillis() + (regSeconds + staggerDone * regSeconds / 2) * 1000L;
            staggerDone++;
            byId.put(id, t);
        }
    }

    void start() {
        if (byId.isEmpty()) return;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> byId.values().forEach(this::tick), 20L, 20L);
        plugin.getLogger().info("Tournaments 24/7 ready: " + String.join(", ", byId.keySet())
                + " (registration " + regSeconds + "s, bracket " + bracketSize + ")");
    }

    // ---------- public API ----------
    boolean anyIn(Player p) {
        for (T t : byId.values()) if (t.entrants.contains(p.getUniqueId())) return true;
        return false;
    }

    boolean inActiveMatch(Player p) {
        for (T t : byId.values())
            if (t.activeMatch != null && (t.activeMatch[0].equals(p.getUniqueId()) || t.activeMatch[1].equals(p.getUniqueId())))
                return true;
        return false;
    }

    void toggleJoin(Player p, String id) {
        T t = byId.get(id);
        if (t == null) { LemonDuels.msg(p, "Unknown tournament '" + id + "'. Tournaments: " + String.join(", ", byId.keySet())); return; }
        if (t.entrants.contains(p.getUniqueId())) {
            if (t.phase != Phase.REGISTRATION) { LemonDuels.msg(p, "The " + t.display + " bracket is already running — you can't drop out mid-tournament. GL! 🏆"); return; }
            t.entrants.remove(p.getUniqueId());
            LemonDuels.msg(p, "Left the " + t.display + " registration.");
            return;
        }
        if (t.phase != Phase.REGISTRATION) {
            LemonDuels.msg(p, "Registration for the " + t.display + " is closed — next cycle opens in " + Math.max(0, (t.endsAt - System.currentTimeMillis()) / 1000) + "s! Use the Tournaments hotbar item to watch for it.");
            return;
        }
        if (plugin.duels.busy(p)) { LemonDuels.msg(p, "Finish your current match/FFA first, then join the tournament."); return; }
        if (t.entrants.size() >= bracketSize) { LemonDuels.msg(p, "The " + t.display + " is full (" + bracketSize + "/" + bracketSize + ")! Next cycle soon."); return; }
        // One tournament at a time per player.
        for (T other : byId.values()) if (other != t && other.entrants.remove(p.getUniqueId()))
            LemonDuels.msg(p, "Switched from the " + other.display + " to the " + t.display + ".");
        t.entrants.add(p.getUniqueId());
        plugin.stats.touch(p);
        LemonDuels.msg(p, "🏆 You're in the " + t.display + "! (" + t.entrants.size() + "/" + bracketSize
                + " entered, starts in " + Math.max(0, (t.endsAt - System.currentTimeMillis()) / 1000) + "s)");
        Bukkit.broadcast(Component.text("🏆 " + p.getName() + " entered the " + t.display + "! (" + t.entrants.size() + "/" + bracketSize + ")", NamedTextColor.GOLD));
    }

    void forceStart(String id) {
        T t = byId.get(id);
        if (t == null) return;
        if (t.phase == Phase.REGISTRATION && t.entrants.size() >= 2) t.endsAt = System.currentTimeMillis();
    }

    void cancel(String id) {
        T t = byId.get(id);
        if (t == null) return;
        UUID[] pair = t.activeMatch;
        t.activeMatch = null;
        t.pending.clear(); t.roundWinners.clear();
        t.champion = t.runnerUp = t.lastLoser = null;
        t.phase = Phase.REGISTRATION;
        t.endsAt = System.currentTimeMillis() + regSeconds * 1000L;
        if (pair != null) {
            Player pa = Bukkit.getPlayer(pair[0]);
            if (pa != null && plugin.duels.inMatch(pa)) plugin.duels.forfeit(pa);
        }
        Bukkit.broadcast(Component.text("🏆 The " + t.display + " was cancelled by an admin — registration reopened!", NamedTextColor.GOLD));
    }

    void onQuit(Player p) {
        for (T t : byId.values()) if (t.phase == Phase.REGISTRATION) t.entrants.remove(p.getUniqueId());
    }

    String statusLine(T t) {
        long left = Math.max(0, (t.endsAt - System.currentTimeMillis()) / 1000);
        return switch (t.phase) {
            case REGISTRATION -> t.display + " " + t.entrants.size() + "/" + bracketSize + " · starts " + left + "s";
            case RUNNING -> t.display + ": " + t.roundLabel + " live";
            case FINISHED -> t.display + ": 🏆 " + name(t.champion) + " won! Next in " + left + "s";
        };
    }

    String scoreboardLine() {
        if (byId.isEmpty()) return null;
        List<String> parts = new ArrayList<>();
        for (T t : byId.values()) parts.add(statusLine(t));
        return String.join("  ·  ", parts);
    }

    // ---------- cycle engine ----------
    private void tick(T t) {
        long now = System.currentTimeMillis();
        switch (t.phase) {
            case REGISTRATION -> {
                long left = Math.max(0, (t.endsAt - now) / 1000);
                if ((left == 30 || left == 10) && left != t.lastAnnounceSec && t.entrants.size() >= 2) {
                    t.lastAnnounceSec = (int) left;
                    Bukkit.broadcast(Component.text("🏆 " + t.display + " starts in " + left + "s! " + t.entrants.size() + "/" + bracketSize + " entered — /tournament join " + t.id + " to play!", NamedTextColor.GOLD));
                }
                if (now >= t.endsAt) {
                    if (t.entrants.size() >= 2) startBracket(t);
                    else {
                        t.endsAt = now + regSeconds * 1000L;
                        t.lastAnnounceSec = -1;
                        Bukkit.broadcast(Component.text("🏆 " + t.display + " registration is open (24/7) — waiting for players… /tournament join " + t.id, NamedTextColor.GOLD));
                    }
                }
            }
            case RUNNING -> tickRunning(t);
            case FINISHED -> {
                if (now >= t.endsAt) {
                    t.entrants.clear(); t.champion = t.runnerUp = t.lastLoser = null;
                    t.roundLabel = ""; t.lastAnnounceSec = -1;
                    t.phase = Phase.REGISTRATION;
                    t.endsAt = now + regSeconds * 1000L;
                    Bukkit.broadcast(Component.text("🏆 Registration reopened for the " + t.display + "! /tournament join " + t.id + " (24/7 — new bracket every cycle)", NamedTextColor.GOLD));
                }
            }
        }
    }

    private void startBracket(T t) {
        List<UUID> alive = new ArrayList<>(t.entrants);
        alive.removeIf(id -> Bukkit.getPlayer(id) == null);
        if (alive.size() < 2) { t.endsAt = System.currentTimeMillis() + regSeconds * 1000L; return; }
        t.phase = Phase.RUNNING;
        buildRound(t, alive);
        StringBuilder names = new StringBuilder();
        for (UUID id : alive) names.append(name(id)).append(", ");
        Bukkit.broadcast(Component.text("🏆 The " + t.display + " has started! " + t.roundLabel + ": " + names.toString().replaceAll(", $", "") + " — good luck, have fun! 🎄", NamedTextColor.GOLD));
    }

    private void buildRound(T t, List<UUID> players) {
        t.pending.clear(); t.roundWinners.clear(); t.activeMatch = null;
        t.roundLabel = players.size() >= 8 ? "Quarterfinals" : players.size() == 4 ? "Semifinals" : players.size() == 2 ? "Final" : "Round of " + players.size();
        for (int i = 0; i + 1 < players.size(); i += 2)
            t.pending.add(new UUID[]{players.get(i), players.get(i + 1)});
        if (players.size() % 2 == 1) {
            UUID bye = players.get(players.size() - 1);
            t.roundWinners.add(bye);
            Player bp = Bukkit.getPlayer(bye);
            if (bp != null) LemonDuels.msg(bp, "You got a bye into the next round of the " + t.display + "! 🏆");
        }
    }

    private void tickRunning(T t) {
        if (t.activeMatch != null) return;
        if (!t.pending.isEmpty()) {
            UUID[] pair = t.pending.peek();
            Player pa = Bukkit.getPlayer(pair[0]), pb = Bukkit.getPlayer(pair[1]);
            if (pa == null || pb == null) {
                t.pending.poll();
                UUID winner = pa != null ? pair[0] : pb != null ? pair[1] : null;
                if (winner != null) {
                    t.roundWinners.add(winner);
                    Bukkit.broadcast(Component.text("🏆 " + name(winner) + " advances in the " + t.display + " (opponent offline).", NamedTextColor.GOLD));
                }
                return;
            }
            if (plugin.duels.busy(pa) || plugin.duels.busy(pb) || inActiveMatch(pa) || inActiveMatch(pb)) return; // wait for them to finish
            boolean started = plugin.duels.startMatch(pa, pb, t.kit, DuelManager.Mode.TOURNAMENT,
                    (winner, loser) -> onMatchEnd(t, winner, loser));
            if (started) {
                t.pending.poll();
                t.activeMatch = pair;
                LemonDuels.msg(pa, "🏆 " + t.roundLabel + " of the " + t.display + " — good luck!");
                LemonDuels.msg(pb, "🏆 " + t.roundLabel + " of the " + t.display + " — good luck!");
            }
            return;
        }
        // Round complete.
        if (t.roundWinners.size() <= 1) {
            UUID champ = t.roundWinners.isEmpty() ? t.lastLoser : t.roundWinners.get(0);
            finish(t, champ, champ != null && champ.equals(t.lastLoser) ? t.runnerUp : t.lastLoser);
        } else {
            List<UUID> next = new ArrayList<>(t.roundWinners);
            buildRound(t, next);
            Bukkit.broadcast(Component.text("🏆 " + t.display + " — " + t.roundLabel + " time! " + next.size() + " players remain.", NamedTextColor.GOLD));
        }
    }

    private void onMatchEnd(T t, UUID winner, UUID loser) {
        if (t.activeMatch == null || !(t.activeMatch[0].equals(winner) || t.activeMatch[1].equals(winner))) return;
        t.activeMatch = null;
        t.lastLoser = loser;
        boolean isFinal = "Final".equals(t.roundLabel);
        if (isFinal) { finish(t, winner, loser); return; }
        t.roundWinners.add(winner);
        if ("Semifinals".equals(t.roundLabel)) {
            Player lp = Bukkit.getPlayer(loser);
            if (lp != null) {
                int coins = plugin.getConfig().getInt("tournaments.coins-semifinal", 100);
                plugin.stats.addCoins(lp, coins);
                LemonDuels.msg(lp, "🏆 Semifinalist! +" + coins + " coins for reaching the final four of the " + t.display + ".");
            }
        }
    }

    private void finish(T t, UUID winner, UUID loser) {
        t.phase = Phase.FINISHED;
        t.champion = winner; t.runnerUp = loser;
        t.endsAt = System.currentTimeMillis() + 15_000L;
        t.pending.clear(); t.activeMatch = null;
        int winCoins = plugin.getConfig().getInt("tournaments.coins-winner", 1000);
        int runCoins = plugin.getConfig().getInt("tournaments.coins-runnerup", 300);
        String wName = name(winner), lName = name(loser);
        Bukkit.broadcast(Component.text("🏆 " + wName + " WINS the " + t.display + "!!! Defeated " + lName + " in the final. +" + winCoins + " coins! 🎄🎉", NamedTextColor.GOLD));
        Player wp = Bukkit.getPlayer(winner);
        if (wp != null) {
            plugin.stats.addCoins(wp, winCoins);
            plugin.stats.incTournamentWin(wp);
            LemonDuels.msg(wp, "🏆 CHAMPION! You won the " + t.display + " and +" + winCoins + " coins!");
        }
        if (loser != null) {
            Player lp = Bukkit.getPlayer(loser);
            if (lp != null) {
                plugin.stats.addCoins(lp, runCoins);
                LemonDuels.msg(lp, "🏆 Runner-up in the " + t.display + "! +" + runCoins + " coins.");
            }
        }
    }

    private static String name(UUID id) {
        if (id == null) return "?";
        Player p = Bukkit.getPlayer(id);
        if (p != null) return p.getName();
        var off = Bukkit.getOfflinePlayer(id);
        return off.getName() == null ? "?" : off.getName();
    }
}
