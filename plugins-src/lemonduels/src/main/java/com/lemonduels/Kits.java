package com.lemonduels;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;

/** Kit parsing/applying from config.yml. Bedrock and Java players share these kits. */
final class Kits {
    private Kits() {}

    static List<String> names(LemonDuels plugin) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("kits");
        return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
    }

    static String display(LemonDuels plugin, String kit) {
        return plugin.getConfig().getString("kits." + kit + ".display", kit);
    }

    static boolean exists(LemonDuels plugin, String kit) {
        return plugin.getConfig().isConfigurationSection("kits." + kit);
    }

    static boolean enabled(LemonDuels plugin, String kit) {
        return exists(plugin, kit) && plugin.getConfig().getBoolean("kits." + kit + ".enabled", true);
    }

    static List<String> enabledNames(LemonDuels plugin) {
        return names(plugin).stream().filter(k -> enabled(plugin, k)).toList();
    }

    static Material icon(LemonDuels plugin, String kit) {
        String m = plugin.getConfig().getString("kits." + kit + ".icon", "DIAMOND_SWORD");
        Material mat = Material.matchMaterial(m == null ? "DIAMOND_SWORD" : m.toUpperCase());
        return mat == null ? Material.DIAMOND_SWORD : mat;
    }

    private static ItemStack parse(String spec) {
        String[] parts = spec.trim().split("\\s+x", 2);
        Material mat = Material.matchMaterial(parts[0].trim().toUpperCase());
        if (mat == null) return null;
        int amount = parts.length > 1 ? Math.max(1, Math.min(64, Integer.parseInt(parts[1].trim()))) : 1;
        return new ItemStack(mat, amount);
    }

    static void apply(LemonDuels plugin, Player p, String kit) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        List<String> armor = plugin.getConfig().getStringList("kits." + kit + ".armor");
        List<ItemStack> armorItems = new ArrayList<>();
        for (String a : armor) { ItemStack i = parse(a); if (i != null) armorItems.add(i); }
        // Material order in config: helmet, chestplate, leggings, boots.
        if (armorItems.size() > 0) inv.setHelmet(armorItems.get(0));
        if (armorItems.size() > 1) inv.setChestplate(armorItems.get(1));
        if (armorItems.size() > 2) inv.setLeggings(armorItems.get(2));
        if (armorItems.size() > 3) inv.setBoots(armorItems.get(3));
        for (String spec : plugin.getConfig().getStringList("kits." + kit + ".items")) {
            ItemStack i = parse(spec);
            if (i != null) inv.addItem(i);
        }
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
    }

    record Snapshot(PlayerInventory inv, ItemStack[] contents, ItemStack[] armor, ItemStack off,
                    org.bukkit.Location loc, double health, int food, float saturation,
                    int level, float exp, org.bukkit.GameMode mode) {
        private static ItemStack[] cloneAll(ItemStack[] in) {
            ItemStack[] out = new ItemStack[in.length];
            for (int i = 0; i < in.length; i++) out[i] = in[i] == null ? null : in[i].clone();
            return out;
        }

        static Snapshot capture(Player p) {
            PlayerInventory inv = p.getInventory();
            ItemStack off = inv.getItemInOffHand();
            return new Snapshot(inv, cloneAll(inv.getContents()), cloneAll(inv.getArmorContents()),
                    off == null ? null : off.clone(),
                    p.getLocation().clone(), p.getHealth(), p.getFoodLevel(), p.getSaturation(),
                    p.getLevel(), p.getExp(), p.getGameMode());
        }
        void restore(Player p) {
            p.getInventory().clear();
            p.getInventory().setContents(contents);
            p.getInventory().setArmorContents(armor);
            p.getInventory().setItemInOffHand(off);
            p.setGameMode(mode);
            p.setLevel(level); p.setExp(exp);
            p.teleport(loc);
            p.setHealth(Math.min(health, p.getMaxHealth()));
            p.setFoodLevel(food); p.setSaturation(saturation); p.setFireTicks(0);
            p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        }
    }
}
