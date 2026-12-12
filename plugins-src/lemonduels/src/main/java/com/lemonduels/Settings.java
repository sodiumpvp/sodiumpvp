package com.lemonduels;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** Per-player preferences shown in the Settings GUI, persisted in settings.yml. */
final class Settings {
    enum Option {
        DUEL_REQUESTS("Duel Requests", "Allow other players to /duel you"),
        SOUNDS("Sounds", "Clicks, countdown and victory sounds"),
        SNOW("Christmas Snow", "Falling snow particles around you in the lobby"),
        SCOREBOARD("Scoreboard", "Sidebar stats on the right side"),
        AUTO_RESPAWN_HINT("Match Tips", "Tips shown in chat before a duel");
        final String label, desc;
        Option(String label, String desc) { this.label = label; this.desc = desc; }
    }

    private final LemonDuels plugin;
    private final File file;
    private YamlConfiguration data;
    private final Map<UUID, EnumMap<Option, Boolean>> cache = new java.util.HashMap<>();

    Settings(LemonDuels plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "settings.yml");
        if (!file.exists()) {
            try { file.getParentFile().mkdirs(); file.createNewFile(); } catch (IOException e) { plugin.getLogger().warning("settings.yml: " + e.getMessage()); }
        }
        data = YamlConfiguration.loadConfiguration(file);
    }

    boolean get(Player p, Option o) {
        var m = cache.computeIfAbsent(p.getUniqueId(), id -> {
            var map = new EnumMap<Option, Boolean>(Option.class);
            for (Option opt : Option.values()) map.put(opt, data.getBoolean(id + "." + opt.name().toLowerCase(), defaultFor(opt)));
            return map;
        });
        return m.getOrDefault(o, defaultFor(o));
    }

    private boolean defaultFor(Option o) {
        return switch (o) {
            case SNOW -> plugin.getConfig().getBoolean("christmas.enabled", true);
            default -> true;
        };
    }

    boolean toggle(Player p, Option o) {
        boolean v = !get(p, o);
        cache.get(p.getUniqueId()).put(o, v);
        data.set(p.getUniqueId() + "." + o.name().toLowerCase(), v);
        save();
        return v;
    }

    private void save() {
        try { data.save(file); } catch (IOException e) { plugin.getLogger().warning("save settings: " + e.getMessage()); }
    }
}
