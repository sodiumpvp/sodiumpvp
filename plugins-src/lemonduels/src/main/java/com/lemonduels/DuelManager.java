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

/** Challenges, ranked/unranked queues, matches, and FFA. One duel per player; arenas are per-kit. */
final class DuelManager {
    enum Phase { COUNTDOWN, FIGHTING }
    enum Mode { RANKED, UNRANKED, TOURNAMENT }

    static final class Match {
        final UUID a, b; final String kit; final Mode mode; final Arenas.Arena arena;
        Phase phase = Phase.COUNTDOWN;
        final Kits.Snapshot snapA, snapB;
        java.util.function.BiConsumer<UUID, UUID> onEnd; // (winner, loser) — used by tournaments
        Match(UUID a, UUID b, String kit, Mode mode, Arenas.Arena arena, Kits.Snapshot sa, Kits.Snapshot sb) {
            this.a = a; this.b = b; this.kit = kit; this.mode = mode; this.arena = arena; snapA = sa; snapB = sb;
        }
    }

    record Challenge(UUID from, String kit, Mode mode, long expiresAt) {}

    private final LemonDuels plugin;
    private final Map<UUID, Match> matches = new HashMap<>();
    private final Map<UUID, Challenge> challenges = new HashMap<>();
    private final Map<String, UUID> queues = new HashMap<>(); // "MODE:kit" -> waiting player
    private final Map<UUID, String> ffa = new HashMap<>();    // player -> kit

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

    boolean arenaReady() { return plugin.arenas.hasAny(); }

    void saveLocation(String key, Location l) {
        String p = key + ".";
        plugin.getConfig().set(p + "world", l.getWorld().getName());
        plugin.getConfig().set(p + "x", l.getX()); plugin.getConfig().set(p + "y", l.getY());
        plugin.getConfig().set(p + "z", l.getZ());
        plugin.getConfig().set(p + "yaw", l.getYaw()); plugin.getConfig().set(p + "pitch", l.getPitch());
        plugin.saveConfig();
    }

    // ---------- state ----------
    boolean inMatch(Player p) { return matches.containsKey(p.getUniqueId()); }
    Match matchOf(Player p) { return matches.get(p.getUniqueId()); }
    boolean inFfa(Player p) { return ffa.containsKey(p.getUniqueId()); }
    String ffaKit(Player p) { return ffa.get(p.getUniqueId()); }
    boolean busy(Player p) { return inMatch(p) || inFfa(p); }

    private static String qkey(Mode m, String kit) { return m.name() + ":" + kit; }

    // ---------- challenges ----------
    void challenge(Player from, Player target, String kit, Mode mode) {
        if (from == target) { LemonDuels.msg(from, "You cannot duel yourself."); return; }
        if (busy(from)) { LemonDuels.msg(from, "Finish your current match or FFA first (/duel leave / /ffa leave)."); return; }
        if (busy(target)) { LemonDuels.msg(from, target.getName() + " is busy right now."); return; }
        if (!plugin.settings.get(target, Settings.Option.DUEL_REQUESTS)) {
            LemonDuels.msg(from, target.getName() + " has duel requests turned off (Settings)."); return;
        }
        challenges.put(target.getUniqueId(), new Challenge(from.getUniqueId(), kit, mode, System.currentTimeMillis()
                + plugin.getConfig().getInt("challenge-timeout-seconds", 30) * 1000L));
        LemonDuels.msg(target, from.getName() + " challenged you to a " + modeName(mode) + " "
                + Kits.display(plugin, kit) + " duel! Type /duel accept or /duel deny.");
        LemonDuels.msg(from, "Challenge sent to " + target.getName() + " (" + Kits.display(plugin, kit) + ", " + modeName(mode) + ").");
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

    // ---------- queues ----------
    void queue(Player p, String kit, Mode mode) {
        if (busy(p)) { LemonDuels.msg(p, "You are already in a match/FFA. Leave first (/duel leave or /ffa leave)."); return; }
        dequeue(p);
        String key = qkey(mode, kit);
        UUID waiting = queues.get(key);
        Player opp = waiting == null ? null : Bukkit.getPlayer(waiting);
        if (opp != null && opp != p && !busy(opp)) {
            if (mode == Mode.RANKED && !rankedClose(p, opp)) {
                LemonDuels.msg(p, "Ranked: no opponent within ELO range yet. You joined the queue behind " + opp.getName() + " — keep waiting!");
                queues.put(key, p.getUniqueId()); // latest waiter wins the slot; previous player re-queues via GUI/leave check
                LemonDuels.msg(opp, "Still searching for a ranked opponent near your ELO…");
                return;
            }
            queues.remove(key);
            LemonDuels.msg(p, "Match found! Fighting " + opp.getName() + " (" + Kits.display(plugin, kit) + ", " + modeName(mode) + ").");
            LemonDuels.msg(opp, "Match found! Fighting " + p.getName() + ".");
            startMatch(opp, p, kit, mode);
        } else {
            queues.put(key, p.getUniqueId());
            LemonDuels.msg(p, "Queued for a " + modeName(mode) + " " + Kits.display(plugin, kit)
                    + " duel. Waiting for an opponent… (right-click the barrier / /duel leave to cancel)");
            plugin.giveQueueItem(p);
        }
    }

    private boolean rankedClose(Player a, Player b) {
        int range = plugin.getConfig().getInt("ranked-elo-range", 250);
        return Math.abs(plugin.stats.elo(a) - plugin.stats.elo(b)) <= range;
    }

    void dequeue(Player p) { queues.values().removeIf(id -> id.equals(p.getUniqueId())); }
    boolean queued(Player p) { return queues.values().contains(p.getUniqueId()); }

    // ---------- matches ----------
    void startMatch(Player a, Player b, String kit, Mode mode) {
        startMatch(a, b, kit, mode, null);
    }

    /** Returns false (without starting) if either player is busy or no arena is free — callers may retry. */
    boolean startMatch(Player a, Player b, String kit, Mode mode, java.util.function.BiConsumer<UUID, UUID> onEnd) {
        if (busy(a) || busy(b)) return false;
        Arenas.Arena arena = plugin.arenas.freeFor(kit);
        if (arena == null) {
            String hint = "No free " + Kits.display(plugin, kit) + " arena right now. An admin can build one in /sodiumadmin → Arenas.";
            LemonDuels.msg(a, hint); LemonDuels.msg(b, hint);
            plugin.getLogger().warning("No free arena for kit " + kit);
            return false;
        }
        arena.busy = true;
        Match m = new Match(a.getUniqueId(), b.getUniqueId(), kit, mode, arena,
                Kits.Snapshot.capture(a), Kits.Snapshot.capture(b));
        m.onEnd = onEnd;
        matches.put(a.getUniqueId(), m); matches.put(b.getUniqueId(), m);
        a.teleport(arena.one); b.teleport(arena.two);
        Kits.apply(plugin, a, kit); Kits.apply(plugin, b, kit);
        giveLeaveItem(a); giveLeaveItem(b);
        int secs = plugin.getConfig().getInt("countdown-seconds", 3);
        String label = modeName(mode) + " " + Kits.display(plugin, kit) + " vs " + b.getName();
        LemonDuels.msg(a, "Fight starts in " + secs + "s — " + label);
        LemonDuels.msg(b, "Fight starts in " + secs + "s — " + modeName(mode) + " " + Kits.display(plugin, kit) + " vs " + a.getName());
        if (plugin.settings.get(a, Settings.Option.AUTO_RESPAWN_HINT)) LemonDuels.msg(a, "Tip: /duel leave forfeits. Good luck — have fun! 🎄");
        new BukkitRunnable() {
            int left = secs;
            public void run() {
                Player pa = Bukkit.getPlayer(m.a), pb = Bukkit.getPlayer(m.b);
                if (pa == null || pb == null || !matches.containsKey(m.a)) { cancel(); return; }
                if (left <= 0) {
                    m.phase = Phase.FIGHTING;
                    title(pa, "FIGHT!", NamedTextColor.RED); title(pb, "FIGHT!", NamedTextColor.RED);
                    sound(pa); sound(pb);
                    LemonDuels.msg(pa, "Fight!"); LemonDuels.msg(pb, "Fight!");
                    cancel(); return;
                }
                title(pa, String.valueOf(left), NamedTextColor.YELLOW);
                title(pb, String.valueOf(left), NamedTextColor.YELLOW);
                if (plugin.settings.get(pa, Settings.Option.SOUNDS)) pa.playSound(pa.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
                if (plugin.settings.get(pb, Settings.Option.SOUNDS)) pb.playSound(pb.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
                left--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
        return true;
    }

    private void sound(Player p) {
        if (plugin.settings.get(p, Settings.Option.SOUNDS)) p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
    }

    private void giveLeaveItem(Player p) {
        var item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.BARRIER);
        var meta = item.getItemMeta();
        meta.displayName(Component.text("Leave Duel", NamedTextColor.RED));
        meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, org.bukkit.persistence.PersistentDataType.STRING, "leave-duel");
        item.setItemMeta(meta);
        p.getInventory().setItem(8, item);
    }

    private void title(Player p, String text, NamedTextColor color) {
        p.showTitle(Title.title(Component.text(text, color), Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofMillis(700), Duration.ZERO)));
    }

    static String modeName(Mode m) { return m == Mode.RANKED ? "Ranked" : m == Mode.TOURNAMENT ? "Tournament" : "Unranked"; }

    void endMatch(Player winner, Player loser, String reason) {
        Match m = matches.get(winner.getUniqueId());
        if (m == null) return;
        boolean ranked = m.mode == Mode.RANKED;
        matches.remove(m.a); matches.remove(m.b);
        m.arena.busy = false;
        challenges.values().removeIf(c -> c.from().equals(m.a) || c.from().equals(m.b));
        int coins = plugin.stats.recordWin(winner, loser, ranked);
        for (Player p : new Player[]{winner, loser}) {
            if (p == null || !p.isOnline()) continue;
            (p.getUniqueId().equals(m.a) ? m.snapA : m.snapB).restore(p);
            p.teleport(lobby());
            p.setHealth(p.getMaxHealth());
            plugin.giveHotbar(p);
        }
        LemonDuels.msg(winner, "You won the " + modeName(m.mode) + " duel vs " + loser.getName() + "! +" + coins + " coins. " + reason);
        LemonDuels.msg(loser, "You lost the " + modeName(m.mode) + " duel vs " + winner.getName() + ". " + reason);
        if (m.mode == Mode.TOURNAMENT) {
            Bukkit.broadcast(Component.text("🏆 " + winner.getName() + " advances in the tournament, defeating " + loser.getName() + "! 🎄", NamedTextColor.GOLD));
        } else {
            Bukkit.broadcast(Component.text("⚔ " + winner.getName() + " defeated " + loser.getName()
                    + " in a " + modeName(m.mode) + " " + Kits.display(plugin, m.kit) + " duel! 🎄", NamedTextColor.GOLD));
        }
        title(winner, "VICTORY", NamedTextColor.GREEN);
        sound(winner);
        if (m.onEnd != null) try { m.onEnd.accept(m.a.equals(winner.getUniqueId()) ? m.a : m.b, m.a.equals(winner.getUniqueId()) ? m.b : m.a); } catch (Exception ignored) {}
    }

    void forfeit(Player p) {
        Match m = matchOf(p);
        if (m == null) { dequeue(p); LemonDuels.msg(p, "You are not in a duel (queue cancelled if you were in one)."); plugin.giveHotbarIfLobby(p); return; }
        Player opp = Bukkit.getPlayer(p.getUniqueId().equals(m.a) ? m.b : m.a);
        if (opp == null) {
            matches.remove(m.a); matches.remove(m.b); m.arena.busy = false;
            ((p.getUniqueId().equals(m.a)) ? m.snapA : m.snapB).restore(p);
            p.teleport(lobby()); plugin.giveHotbar(p);
            if (m.onEnd != null) try {
                UUID winner = p.getUniqueId().equals(m.a) ? m.b : m.a;
                m.onEnd.accept(winner, p.getUniqueId());
            } catch (Exception ignored) {}
            return;
        }
        endMatch(opp, p, "(" + p.getName() + " left the duel)");
    }

    // ---------- FFA ----------
    void joinFfa(Player p, String kit) {
        if (inMatch(p)) { LemonDuels.msg(p, "Finish your duel first (/duel leave)."); return; }
        Arenas.Arena arena = plugin.arenas.anyFor(kit);
        if (arena == null) { LemonDuels.msg(p, "No " + Kits.display(plugin, kit) + " arena built yet. An admin can build one in /sodiumadmin → Arenas."); return; }
        dequeue(p);
        ffa.put(p.getUniqueId(), kit);
        Kits.Snapshot.capture(p); // snapshot taken by apply path below via restore-to-lobby on leave instead
        p.teleport(pickSpawn(arena, p));
        Kits.apply(plugin, p, kit);
        var item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.BARRIER);
        var meta = item.getItemMeta();
        meta.displayName(Component.text("Leave FFA", NamedTextColor.RED));
        meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, org.bukkit.persistence.PersistentDataType.STRING, "leave-ffa");
        item.setItemMeta(meta);
        p.getInventory().setItem(8, item);
        LemonDuels.msg(p, "Joined " + Kits.display(plugin, kit) + " FFA! Kills earn coins. Right-click the barrier or /ffa leave to exit.");
    }

    private Location pickSpawn(Arenas.Arena arena, Player p) {
        // Alternate ends of the arena so FFA spawns are not stacked on one player.
        return (System.currentTimeMillis() / 1000 + p.getEntityId()) % 2 == 0 ? arena.one : arena.two;
    }

    void leaveFfa(Player p, boolean silent) {
        if (ffa.remove(p.getUniqueId()) == null) return;
        p.getInventory().clear();
        p.setFireTicks(0);
        p.teleport(lobby());
        p.setHealth(p.getMaxHealth()); p.setFoodLevel(20);
        plugin.giveHotbar(p);
        if (!silent) LemonDuels.msg(p, "Left FFA. Back to the lobby 🎄");
    }

    /** Called when an FFA player dies (after respawn): re-kit and drop them at a spawn point. */
    void respawnFfa(Player p) {
        String kit = ffa.get(p.getUniqueId());
        if (kit == null) return;
        Arenas.Arena arena = plugin.arenas.anyFor(kit);
        if (arena == null) { leaveFfa(p, true); return; }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !ffa.containsKey(p.getUniqueId())) return;
            p.teleport(pickSpawn(arena, p));
            Kits.apply(plugin, p, kit);
            var item = new org.bukkit.inventory.ItemStack(org.bukkit.Material.BARRIER);
            var meta = item.getItemMeta();
            meta.displayName(Component.text("Leave FFA", NamedTextColor.RED));
            meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, org.bukkit.persistence.PersistentDataType.STRING, "leave-ffa");
            item.setItemMeta(meta);
            p.getInventory().setItem(8, item);
        }, 10L);
    }

    int ffaCount(String kit) {
        int n = 0; for (String k : ffa.values()) if (k.equals(kit)) n++; return n;
    }

    void onQuit(Player p) {
        dequeue(p);
        challenges.remove(p.getUniqueId());
        ffa.remove(p.getUniqueId());
        Match m = matchOf(p);
        if (m != null) forfeit(p);
    }

    void cleanupOnDisable() {
        for (Match m : new java.util.HashSet<>(matches.values())) {
            Player a = Bukkit.getPlayer(m.a), b = Bukkit.getPlayer(m.b);
            if (a != null) { m.snapA.restore(a); a.teleport(lobby()); }
            if (b != null) { m.snapB.restore(b); b.teleport(lobby()); }
            m.arena.busy = false;
        }
        matches.clear(); ffa.clear(); queues.clear();
    }
}
