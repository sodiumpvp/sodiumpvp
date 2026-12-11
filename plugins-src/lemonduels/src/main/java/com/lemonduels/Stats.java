package com.lemonduels;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent win/loss/elo stats in stats.yml. */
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

    private void save() {
        try { data.save(file); } catch (IOException e) { plugin.getLogger().warning("save stats: " + e.getMessage()); }
    }

    private String path(UUID id) { return "players." + id; }

    void touch(Player p) {
        String b = path(p.getUniqueId()) + ".";
        if (!data.isSet(b + "elo")) {
            data.set(b + "name", p.getName());
            data.set(b + "wins", 0); data.set(b + "losses", 0);
            data.set(b + "streak", 0); data.set(b + "best-streak", 0);
            data.set(b + "elo", 1000);
            save();
        } else {
            data.set(b + "name", p.getName());
        }
    }

    void recordWin(Player winner, Player loser) {
        int swing = plugin.getConfig().getInt("elo-change", 16);
        apply(winner, true, swing);
        apply(loser, false, -swing);
        save();
    }

    private void apply(Player p, boolean won, int eloDelta) {
        touch(p);
        String b = path(p.getUniqueId()) + ".";
        if (won) {
            int streak = data.getInt(b + "streak") + 1;
            data.set(b + "wins", data.getInt(b + "wins") + 1);
            data.set(b + "streak", streak);
            data.set(b + "best-streak", Math.max(streak, data.getInt(b + "best-streak")));
        } else {
            data.set(b + "losses", data.getInt(b + "losses") + 1);
            data.set(b + "streak", 0);
        }
        data.set(b + "elo", Math.max(0, data.getInt(b + "elo", 1000) + eloDelta));
    }

    String summary(UUID id, String fallbackName) {
        String b = path(id) + ".";
        if (!data.isSet(b + "elo")) return fallbackName + ": no duels played yet (ELO 1000).";
        return data.getString(b + "name", fallbackName)
                + " — Wins: " + data.getInt(b + "wins") + " | Losses: " + data.getInt(b + "losses")
                + " | Streak: " + data.getInt(b + "streak") + " (best " + data.getInt(b + "best-streak") + ")"
                + " | ELO: " + data.getInt(b + "elo");
    }

    List<String> leaderboard(int limit) {
        List<String> out = new ArrayList<>();
        var section = data.getConfigurationSection("players");
        if (section == null) return List.of("No duels played yet.");
        var rows = new ArrayList<UUID>();
        section.getKeys(false).forEach(k -> { try { rows.add(UUID.fromString(k)); } catch (IllegalArgumentException ignored) {} });
        rows.sort((a, b) -> Integer.compare(data.getInt(path(b) + ".elo"), data.getInt(path(a) + ".elo")));
        int n = 0;
        for (UUID id : rows) {
            if (++n > limit) break;
            out.add("#" + n + " " + summary(id, id.toString()));
        }
        return out;
    }
}
