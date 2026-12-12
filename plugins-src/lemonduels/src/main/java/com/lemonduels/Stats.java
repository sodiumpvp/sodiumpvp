package com.lemonduels;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent stats in stats.yml: duels (ranked/unranked), FFA, ELO, coins, streaks. */
final class Stats {
    private final LemonDuels plugin;
    private final File file;
    private YamlConfiguration data;

    Stats(LemonDuels plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
        load();
    }

    private void load() {
        if (!file.exists()) {
            try { file.getParentFile().mkdirs(); file.createNewFile(); } catch (IOException e) { plugin.getLogger().warning("stats.yml: " + e.getMessage()); }
        }
        data = YamlConfiguration.loadConfiguration(file);
    }

    void save() {
        try { data.save(file); } catch (IOException e) { plugin.getLogger().warning("save stats: " + e.getMessage()); }
    }

    private String path(UUID id) { return "players." + id; }

    void touch(Player p) {
        String b = path(p.getUniqueId()) + ".";
        data.set(b + "name", p.getName());
        if (!data.isSet(b + "elo")) {
            data.set(b + "wins", 0); data.set(b + "losses", 0);
            data.set(b + "ranked-wins", 0); data.set(b + "ranked-losses", 0);
            data.set(b + "unranked-wins", 0); data.set(b + "unranked-losses", 0);
            data.set(b + "ffa-kills", 0); data.set(b + "ffa-deaths", 0);
            data.set(b + "coins", 0);
            data.set(b + "streak", 0); data.set(b + "best-streak", 0);
            data.set(b + "elo", 1000);
            save();
        }
    }

    int get(UUID id, String field, int def) { return data.getInt(path(id) + "." + field, def); }
    int elo(Player p) { touch(p); return get(p.getUniqueId(), "elo", 1000); }
    int coins(Player p) { touch(p); return get(p.getUniqueId(), "coins", 0); }

    void addCoins(Player p, int amount) {
        touch(p);
        data.set(path(p.getUniqueId()) + ".coins", Math.max(0, coins(p) + amount));
        save();
    }

    void incTournamentWin(Player p) {
        touch(p);
        data.set(path(p.getUniqueId()) + ".tournament-wins", get(p.getUniqueId(), "tournament-wins", 0) + 1);
        save();
    }

    int tournamentWins(Player p) { return get(p.getUniqueId(), "tournament-wins", 0); }

    /** ranked == true only moves ELO. Returns coins awarded to the winner. */
    int recordWin(Player winner, Player loser, boolean ranked) {
        touch(winner); touch(loser);
        int swing = ranked ? plugin.getConfig().getInt("elo-change", 16) : 0;
        apply(winner, true, swing, ranked);
        apply(loser, false, -swing, ranked);
        int reward = plugin.getConfig().getInt(ranked ? "coins-win-ranked" : "coins-win-unranked", ranked ? 250 : 100);
        data.set(path(winner.getUniqueId()) + ".coins", get(winner.getUniqueId(), "coins", 0) + reward);
        save();
        return reward;
    }

    private void apply(Player p, boolean won, int eloDelta, boolean ranked) {
        String b = path(p.getUniqueId()) + ".";
        String wKey = ranked ? "ranked-wins" : "unranked-wins";
        String lKey = ranked ? "ranked-losses" : "unranked-losses";
        if (won) {
            int streak = data.getInt(b + "streak") + 1;
            data.set(b + "wins", data.getInt(b + "wins") + 1);
            data.set(b + wKey, data.getInt(b + wKey) + 1);
            data.set(b + "streak", streak);
            data.set(b + "best-streak", Math.max(streak, data.getInt(b + "best-streak")));
        } else {
            data.set(b + "losses", data.getInt(b + "losses") + 1);
            data.set(b + lKey, data.getInt(b + lKey) + 1);
            data.set(b + "streak", 0);
        }
        if (ranked) data.set(b + "elo", Math.max(0, data.getInt(b + "elo", 1000) + eloDelta));
    }

    void recordFfaKill(Player killer, Player victim) {
        if (killer != null && killer != victim) {
            touch(killer);
            String b = path(killer.getUniqueId()) + ".";
            data.set(b + "ffa-kills", data.getInt(b + "ffa-kills") + 1);
            data.set(b + "coins", data.getInt(b + "coins", 0) + plugin.getConfig().getInt("coins-ffa-kill", 10));
        }
        if (victim != null) {
            touch(victim);
            String b = path(victim.getUniqueId()) + ".";
            data.set(b + "ffa-deaths", data.getInt(b + "ffa-deaths") + 1);
        }
        save();
    }

    String rankTitle(int elo) {
        if (elo >= 1800) return "🎄 Christmas Legend";
        if (elo >= 1500) return "Grandmaster";
        if (elo >= 1300) return "Diamond";
        if (elo >= 1150) return "Emerald";
        if (elo >= 1000) return "Gold";
        if (elo >= 800) return "Silver";
        return "Bronze";
    }

    String summary(UUID id, String fallbackName) {
        String b = path(id) + ".";
        if (!data.isSet(b + "elo")) return fallbackName + ": no duels played yet (ELO 1000, Gold).";
        int elo = data.getInt(b + "elo");
        return data.getString(b + "name", fallbackName)
                + " — ELO: " + elo + " (" + rankTitle(elo) + ")"
                + " | Wins: " + data.getInt(b + "wins") + " (Ranked " + data.getInt(b + "ranked-wins") + " / Unranked " + data.getInt(b + "unranked-wins") + ")"
                + " | Losses: " + data.getInt(b + "losses")
                + " | Streak: " + data.getInt(b + "streak") + " (best " + data.getInt(b + "best-streak") + ")"
                + " | FFA K/D: " + data.getInt(b + "ffa-kills") + "/" + data.getInt(b + "ffa-deaths")
                + " | Coins: " + data.getInt(b + "coins", 0);
    }

    record Row(UUID id, String name, int elo) {}

    List<Row> top(int limit) {
        var section = data.getConfigurationSection("players");
        if (section == null) return List.of();
        var rows = new ArrayList<UUID>();
        section.getKeys(false).forEach(k -> { try { rows.add(UUID.fromString(k)); } catch (IllegalArgumentException ignored) {} });
        rows.sort((a, b) -> Integer.compare(data.getInt(path(b) + ".elo"), data.getInt(path(a) + ".elo")));
        List<Row> out = new ArrayList<>();
        for (UUID id : rows) {
            if (out.size() >= limit) break;
            // Only show players who have actually played a ranked/unranked duel.
            if (data.getInt(path(id) + ".wins") + data.getInt(path(id) + ".losses") == 0) continue;
            out.add(new Row(id, data.getString(path(id) + ".name", id.toString()), data.getInt(path(id) + ".elo", 1000)));
        }
        return out;
    }

    List<String> leaderboard(int limit) {
        List<String> out = new ArrayList<>();
        var rows = top(limit);
        if (rows.isEmpty()) return List.of("No duels played yet. Be the first SodiumPvP champion! 🎄");
        int n = 0;
        for (Row r : rows) out.add("#" + (++n) + " " + summary(r.id(), r.name()));
        return out;
    }
}
