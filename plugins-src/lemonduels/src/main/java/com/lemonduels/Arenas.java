package com.lemonduels;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Arena registry (arenas.yml) plus the Christmas builders.
 * Every kit gets its own arena design; one arena hosts one duel at a time,
 * and FFA players share their kit's arenas as respawn points.
 */
final class Arenas {
    static final class Arena {
        final String id, kit;
        final Location one, two;
        boolean busy;
        Arena(String id, String kit, Location one, Location two) { this.id = id; this.kit = kit; this.one = one; this.two = two; }
    }

    private final LemonDuels plugin;
    private final File file;
    private YamlConfiguration data;
    private final List<Arena> arenas = new ArrayList<>();

    Arenas(LemonDuels plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) {
            try { file.getParentFile().mkdirs(); file.createNewFile(); } catch (IOException e) { plugin.getLogger().warning("arenas.yml: " + e.getMessage()); }
        }
        data = YamlConfiguration.loadConfiguration(file);
        load();
    }

    private void load() {
        arenas.clear();
        var root = data.getConfigurationSection("arenas");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            String kit = root.getString(id + ".kit", "sword");
            Location one = readLoc(id + ".one"), two = readLoc(id + ".two");
            if (one != null && two != null) arenas.add(new Arena(id, kit, one, two));
        }
    }

    private Location readLoc(String path) {
        var s = data.getConfigurationSection(path);
        if (s == null) return null;
        World w = org.bukkit.Bukkit.getWorld(s.getString("world", "world"));
        return w == null ? null : new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    private void writeLoc(String path, Location l) {
        data.set(path + ".world", l.getWorld().getName());
        data.set(path + ".x", l.getX()); data.set(path + ".y", l.getY()); data.set(path + ".z", l.getZ());
        data.set(path + ".yaw", l.getYaw()); data.set(path + ".pitch", l.getPitch());
    }

    private void save() {
        try { data.save(file); } catch (IOException e) { plugin.getLogger().warning("save arenas: " + e.getMessage()); }
    }

    List<Arena> all() { return arenas; }
    boolean hasAny() { return !arenas.isEmpty(); }

    Arena freeFor(String kit) {
        for (Arena a : arenas) if (a.kit.equals(kit) && !a.busy) return a;
        return null;
    }

    Arena anyFor(String kit) {
        for (Arena a : arenas) if (a.kit.equals(kit)) return a;
        return null;
    }

    /** Builds a kit arena centred at c, registers it, then runs done on the main thread. */
    void buildKitArena(Location c, String kit, Runnable done) {
        preload(c, 24, () -> {
            int cx = c.getBlockX(), cz = c.getBlockZ(), y = c.getBlockY() - 1;
            World w = c.getWorld();
            Material floor = switch (kit) {
                case "archer" -> Material.SPRUCE_PLANKS;
                case "axe", "axe-lt" -> Material.COBBLESTONE;
                case "nodebuff" -> Material.SNOW_BLOCK;
                case "smp", "smp-lt" -> Material.DEEPSLATE_BRICKS;
                default -> Material.STONE_BRICKS;
            };
            for (int x = cx - 20; x <= cx + 20; x++)
                for (int z = cz - 20; z <= cz + 20; z++) {
                    boolean border = x == cx - 20 || x == cx + 20 || z == cz - 20 || z == cz + 20;
                    w.getBlockAt(x, y, z).setType(border ? Material.SNOW_BLOCK : floor);
                    for (int dy = 1; dy <= 6; dy++) w.getBlockAt(x, y + dy, z).setType(Material.AIR);
                }
            decorateKitArena(w, cx, cz, y, kit);
            String id = kit + "-" + (countFor(kit) + 1);
            while (byId(id) != null) id = kit + "-" + (System.currentTimeMillis() % 100000);
            Location one = new Location(w, cx - 15 + .5, y + 1, cz + .5, 90f, 0f);
            Location two = new Location(w, cx + 15 + .5, y + 1, cz + .5, -90f, 0f);
            Arena a = new Arena(id, kit, one, two);
            arenas.add(a);
            data.set("arenas." + id + ".kit", kit);
            writeLoc("arenas." + id + ".one", one);
            writeLoc("arenas." + id + ".two", two);
            save();
            plugin.getLogger().info("Built " + Kits.display(plugin, kit) + " arena '" + id + "' at " + cx + "," + cz);
            done.run();
        });
    }

    private Arena byId(String id) { for (Arena a : arenas) if (a.id.equals(id)) return a; return null; }
    private int countFor(String kit) { int n = 0; for (Arena a : arenas) if (a.kit.equals(kit)) n++; return n; }

    void delete(Arena a) {
        arenas.remove(a);
        data.set("arenas." + a.id, null);
        save();
    }

    /** Starter spawn: Christmas plaza at world spawn with a lobby point, trees and kit pads. */
    void buildSpawn(Location c, Runnable done) {
        preload(c, 40, () -> {
            int cx = c.getBlockX(), cz = c.getBlockZ(), y = c.getBlockY() - 1;
            World w = c.getWorld();
            for (int x = cx - 35; x <= cx + 35; x++)
                for (int z = cz - 35; z <= cz + 35; z++) {
                    int dx = Math.abs(x - cx), dz = Math.abs(z - cz);
                    boolean border = dx == 35 || dz == 35;
                    boolean ring = dx == 34 || dz == 34;
                    Material m = border ? Material.RED_WOOL : ring ? Material.SPRUCE_LEAVES
                            : ((x + z) % 2 == 0 ? Material.SNOW_BLOCK : Material.STONE_BRICKS);
                    w.getBlockAt(x, y, z).setType(m);
                    for (int dy = 1; dy <= 8; dy++) w.getBlockAt(x, y + dy, z).setType(Material.AIR);
                }
            // Corner Christmas trees + centre star
            tree(w, cx - 30, y + 1, cz - 30, 6); tree(w, cx + 30, y + 1, cz - 30, 6);
            tree(w, cx - 30, y + 1, cz + 30, 6); tree(w, cx + 30, y + 1, cz + 30, 6);
            w.getBlockAt(cx, y + 1, cz).setType(Material.RED_WOOL);
            w.getBlockAt(cx, y + 2, cz).setType(Material.GLOWSTONE);
            w.getBlockAt(cx, y + 3, cz).setType(Material.GOLD_BLOCK);
            // Four kit pads (coloured wool) pointing at each arena direction
            w.getBlockAt(cx, y + 1, cz - 8).setType(Material.WHITE_WOOL);
            w.getBlockAt(cx, y + 1, cz + 8).setType(Material.BROWN_WOOL);
            w.getBlockAt(cx - 8, y + 1, cz).setType(Material.RED_WOOL);
            w.getBlockAt(cx + 8, y + 1, cz).setType(Material.LIME_WOOL);
            Location lobby = new Location(w, cx + .5, y + 1, cz + .5, 0f, 0f);
            plugin.duels.saveLocation("lobby", lobby);
            plugin.getLogger().info("Built SodiumPvP Christmas spawn at " + cx + "," + cz);
            done.run();
        });
    }

    /** Full starter pack: spawn + one themed arena per enabled kit, offset in four directions. */
    void buildStarterPack(Runnable done) {
        Location spawn = org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().clone();
        buildSpawn(spawn, () -> {
            var kits = new java.util.ArrayList<>(Kits.enabledNames(plugin));
            kits.removeIf(k -> anyFor(k) != null);
            if (kits.isEmpty()) { done.run(); return; }
            plugin.getLogger().info("SodiumPvP starter pack requested (" + kits.size() + " new kit arenas queued).");
            buildNextKit(spawn, kits, 0, done);
        });
    }

    /** Builds starter-pack arenas one at a time so chunk gen never stalls the main thread. */
    private void buildNextKit(Location spawn, java.util.List<String> kits, int idx, Runnable done) {
        if (idx >= kits.size()) { done.run(); return; }
        String kit = kits.get(idx);
        // Ring of offsets around spawn so every kit (incl. MCTier subtiers) gets its own arena.
        int[][] ring = {{-110, 0}, {110, 0}, {0, 110}, {0, -110}, {-110, -110}, {110, 110}, {110, -110}, {-110, 110}, {220, 0}, {0, 220}, {-220, 0}, {0, -220}};
        int[] off = ring[Math.floorMod(idx, ring.length)];
        int ringNo = Math.floorDiv(idx, ring.length);
        Location c = spawn.clone().add(off[0] + ringNo * 260, 0, off[1] + ringNo * 260);
        preload(c, 32, () -> {
            c.setY(c.getWorld().getHighestBlockYAt(c.getBlockX(), c.getBlockZ()) + 1);
            buildKitArena(c, kit, () -> org.bukkit.Bukkit.getScheduler()
                    .runTaskLater(plugin, () -> buildNextKit(spawn, kits, idx + 1, done), 20L));
        });
    }


    private void decorateKitArena(World w, int cx, int cz, int y, String kit) {
        switch (kit) {
            case "archer" -> {
                // Two sniper towers at the spawns + a mid wall with a gap.
                tower(w, cx - 15, y + 1, cz); tower(w, cx + 15, y + 1, cz);
                for (int z = cz - 6; z <= cz + 6; z++) if (Math.abs(z - cz) > 1)
                    w.getBlockAt(cx, y + 1, z).setType(Material.SPRUCE_PLANKS);
                tree(w, cx, y + 1, cz - 12, 4); tree(w, cx, y + 1, cz + 12, 4);
            }
            case "axe" -> {
                // Pillars to fight around, chopping-block centre.
                int[][] pillars = {{-8, -8}, {8, -8}, {-8, 8}, {8, 8}, {-8, 0}, {8, 0}};
                for (int[] p : pillars)
                    for (int dy = 0; dy < 3; dy++) w.getBlockAt(cx + p[0], y + 1 + dy, cz + p[1]).setType(Material.STONE_BRICKS);
                w.getBlockAt(cx, y + 1, cz).setType(Material.OAK_LOG);
                tree(w, cx - 17, y + 1, cz - 17, 4); tree(w, cx + 17, y + 1, cz + 17, 4);
            }
            case "nodebuff" -> {
                // Icy patches + red-wool centre stripe, trees in the corners.
                for (int x = cx - 6; x <= cx + 6; x += 3)
                    for (int z = cz - 6; z <= cz + 6; z += 3)
                        w.getBlockAt(x, y, z).setType(Material.ICE);
                for (int z = cz - 20; z <= cz + 20; z++) w.getBlockAt(cx, y, z).setType(Material.RED_WOOL);
                tree(w, cx - 17, y + 1, cz - 17, 5); tree(w, cx + 17, y + 1, cz - 17, 5);
                tree(w, cx - 17, y + 1, cz + 17, 5); tree(w, cx + 17, y + 1, cz + 17, 5);
            }
            default -> { // sword: clean flat arena, lamp corners, centre star
                int[][] corners = {{-19, -19}, {19, -19}, {-19, 19}, {19, 19}};
                for (int[] p : corners) {
                    w.getBlockAt(cx + p[0], y + 1, cz + p[1]).setType(Material.SPRUCE_FENCE);
                    w.getBlockAt(cx + p[0], y + 2, cz + p[1]).setType(Material.GLOWSTONE);
                }
                tree(w, cx, y + 1, cz - 17, 4);
            }
        }
    }

    private void tower(World w, int x, int y, int z) {
        for (int dy = 0; dy < 6; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    Material m = (dy == 5) ? Material.SNOW_BLOCK : Material.SPRUCE_LOG;
                    w.getBlockAt(x + dx, y + dy, z + dz).setType(m);
                }
        w.getBlockAt(x, y + 6, z).setType(Material.GLOWSTONE);
    }

    private void tree(World w, int x, int y, int z, int height) {
        for (int dy = 0; dy < height; dy++) w.getBlockAt(x, y + dy, z).setType(Material.SPRUCE_LOG);
        for (int layer = 0; layer < height - 1; layer++) {
            int r = Math.max(1, 2 - (layer / 2));
            int ly = y + height - 2 - layer;
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) == r && Math.abs(dz) == r && (dx + dz) % 2 == 0) continue;
                    w.getBlockAt(x + dx, ly, z + dz).setType(Material.SPRUCE_LEAVES);
                    long h = (x * 31L + z * 17L + ly * 7L + dx * 3L + dz * 5L);
                    if (Math.floorMod(h, 9) == 0) w.getBlockAt(x + dx, ly, z + dz).setType(Material.RED_WOOL);
                    else if (Math.floorMod(h, 13) == 0) w.getBlockAt(x + dx, ly, z + dz).setType(Material.GLOWSTONE);
                }
        }
        w.getBlockAt(x, y + height, z).setType(Material.GLOWSTONE);
    }

    /**
     * Preloads chunks around c async (sync loading stalls the server), then runs build on the main thread.
     * Queues only 2 chunk loads per tick: scheduling dozens in one tick blocks the main thread
     * in ticket processing and trips Paper's watchdog.
     */
    private void preload(Location c, int radius, Runnable build) {
        World w = c.getWorld();
        var coords = new ArrayList<int[]>();
        for (int x = c.getBlockX() - radius; x <= c.getBlockX() + radius; x += 16)
            for (int z = c.getBlockZ() - radius; z <= c.getBlockZ() + radius; z += 16)
                coords.add(new int[]{x, z});
        var futures = new ArrayList<java.util.concurrent.CompletableFuture<org.bukkit.Chunk>>();
        int[] idx = {0};
        org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = org.bukkit.Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (int i = 0; i < 2 && idx[0] < coords.size(); i++) {
                int[] xz = coords.get(idx[0]++);
                futures.add(w.getChunkAtAsync(xz[0], xz[1]));
            }
            if (idx[0] >= coords.size()) {
                task[0].cancel();
                java.util.concurrent.CompletableFuture.allOf(futures.toArray(new java.util.concurrent.CompletableFuture[0]))
                        .thenAccept(v -> org.bukkit.Bukkit.getScheduler().runTask(plugin, build));
            }
        }, 0L, 1L);
    }
}
