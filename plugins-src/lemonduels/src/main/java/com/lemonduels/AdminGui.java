package com.lemonduels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * OP-only SodiumPvP admin UI. Everything here writes to config.yml / arenas.yml,
 * so the spawn, arenas, kits and server settings are all customizable in-game.
 */
final class AdminGui implements Listener {
    private final LemonDuels plugin;

    AdminGui(LemonDuels plugin) { this.plugin = plugin; }

    boolean isAdmin(Player p) { return p.isOp() || p.hasPermission(LemonDuels.ADMIN_PERM); }

    private ItemStack item(Material mat, String name, NamedTextColor color, String id, String arg, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color));
        meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, PersistentDataType.STRING, id);
        if (arg != null) meta.getPersistentDataContainer().set(LemonDuels.KIT_TAG, PersistentDataType.STRING, arg);
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(Component.text(l, NamedTextColor.GRAY));
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }

    private Inventory open(Player p, String type, String title, int rows) {
        Gui.Holder h = new Gui.Holder(type);
        Inventory inv = Bukkit.createInventory(h, rows * 9, Component.text(title, NamedTextColor.DARK_RED));
        h.inv = inv;
        ItemStack glass = item(Material.RED_STAINED_GLASS_PANE, " ", NamedTextColor.DARK_RED, "border", null);
        for (int i = 0; i < inv.getSize(); i++)
            if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
        p.openInventory(inv);
        return inv;
    }

    void openMain(Player p) {
        if (!isAdmin(p)) { LemonDuels.msg(p, "⛔ Admin panel is for operators only."); return; }
        Inventory inv = open(p, "admin-main", "🎄 SodiumPvP Admin", 4);
        inv.setItem(10, item(Material.GRASS_BLOCK, "Build Starter Pack", NamedTextColor.GREEN, "build-pack", null,
                "Builds the Christmas spawn + one arena per kit", "around world spawn. Takes a few seconds."));
        inv.setItem(11, item(Material.DIAMOND_SWORD, "Kits", NamedTextColor.AQUA, "open-kits", null,
                "Rename kits, toggle them on/off, pick icons"));
        inv.setItem(12, item(Material.ENDER_PEARL, "Arenas", NamedTextColor.AQUA, "open-arenas", null,
                "Build arenas at your location, teleport, delete"));
        inv.setItem(13, item(Material.COMPARATOR, "Server Settings", NamedTextColor.YELLOW, "open-server-settings", null,
                "Countdown, ELO swing, coins, theme…"));
        inv.setItem(14, item(Material.WRITABLE_BOOK, "Broadcast Message", NamedTextColor.GOLD, "broadcast", null,
                "Send a chat message to everyone"));
        inv.setItem(15, item(Material.REDSTONE_BLOCK, "Restart Server", NamedTextColor.RED, "restart", null,
                "Bukkit.shutdown() — watchdog/Docker will restart it", "Shift-click to confirm"));
        inv.setItem(16, item(Material.PAPER, "Reload Config", NamedTextColor.WHITE, "reload-config", null,
                "Reload config.yml from disk"));
        inv.setItem(31, item(Material.BARRIER, "Close", NamedTextColor.RED, "close", null));
    }

    void openKits(Player p) {
        Inventory inv = open(p, "admin-kits", "🎄 Admin — Kits", 4);
        var kits = Kits.names(plugin);
        for (int i = 0; i < kits.size() && i < 14; i++) {
            String kit = kits.get(i);
            boolean enabled = Kits.enabled(plugin, kit);
            inv.setItem(10 + i, item(Kits.icon(plugin, kit), Kits.display(plugin, kit) + (enabled ? "" : " (disabled)"),
                    enabled ? NamedTextColor.AQUA : NamedTextColor.GRAY, "kit-edit", kit,
                    "Click: rename (chat prompt)",
                    "Shift-click: toggle enabled",
                    "Middle-click: cycle icon"));
        }
        inv.setItem(31, item(Material.ARROW, "Back", NamedTextColor.WHITE, "back", null));
    }

    void openArenas(Player p) {
        Inventory inv = open(p, "admin-arenas", "🎄 Admin — Arenas", 5);
        int slot = 10;
        for (var a : plugin.arenas.all()) {
            if (slot > 30) break;
            inv.setItem(slot++, item(Kits.icon(plugin, a.kit), a.id + (a.busy ? " (in use)" : ""), NamedTextColor.AQUA, "arena-info", a.id,
                    "Kit: " + Kits.display(plugin, a.kit),
                    "Click: teleport to spawn 1",
                    "Shift-click: delete arena"));
        }
        // Build a new arena for each kit at the admin's current location.
        int bslot = 37;
        for (String kit : Kits.enabledNames(plugin)) {
            if (bslot > 43) break;
            inv.setItem(bslot++, item(Material.GRASS_BLOCK, "+ " + Kits.display(plugin, kit) + " arena here", NamedTextColor.GREEN, "arena-build", kit,
                    "Builds a themed " + Kits.display(plugin, kit) + " arena centred on you"));
        }
        inv.setItem(40, item(Material.BEACON, "Set Lobby Here", NamedTextColor.GOLD, "set-lobby", null,
                "Sets the lobby spawn to your location"));
        p.openInventory(inv);
    }

    void openServerSettings(Player p) {
        Inventory inv = open(p, "admin-settings", "🎄 Admin — Server Settings", 4);
        var c = plugin.getConfig();
        inv.setItem(10, numItem("Countdown seconds", c.getInt("countdown-seconds", 3), "countdown-seconds"));
        inv.setItem(11, numItem("Challenge timeout (s)", c.getInt("challenge-timeout-seconds", 30), "challenge-timeout-seconds"));
        inv.setItem(12, numItem("Ranked ELO swing", c.getInt("elo-change", 16), "elo-change"));
        inv.setItem(13, numItem("Ranked match ELO range", c.getInt("ranked-elo-range", 250), "ranked-elo-range"));
        inv.setItem(14, numItem("Coins — ranked win", c.getInt("coins-win-ranked", 250), "coins-win-ranked"));
        inv.setItem(15, numItem("Coins — unranked win", c.getInt("coins-win-unranked", 100), "coins-win-unranked"));
        inv.setItem(16, numItem("Coins — FFA kill", c.getInt("coins-ffa-kill", 10), "coins-ffa-kill"));
        boolean theme = c.getBoolean("christmas.enabled", true);
        inv.setItem(20, item(theme ? Material.RED_WOOL : Material.GRAY_WOOL, "Christmas Theme: " + (theme ? "ON" : "OFF"),
                theme ? NamedTextColor.GREEN : NamedTextColor.GRAY, "toggle-theme", null,
                "Snow particles, titles and join messages"));
        inv.setItem(21, item(Material.NAME_TAG, "Server MOTD", NamedTextColor.YELLOW, "edit-motd", null,
                "Current is in server.properties — this edits it", "in the config copy below after restart"));
        inv.setItem(31, item(Material.ARROW, "Back", NamedTextColor.WHITE, "back", null));
    }

    private ItemStack numItem(String label, int value, String key) {
        return item(Material.PAPER, label + ": " + value, NamedTextColor.YELLOW, "num-setting", key,
                "Click, then type the new number in chat");
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Gui.Holder h)) return;
        if (!h.type.startsWith("admin-")) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!isAdmin(p)) { LemonDuels.msg(p, "⛔ Operators only."); p.closeInventory(); return; }
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        var pdc = clicked.getItemMeta().getPersistentDataContainer();
        String id = pdc.get(LemonDuels.ITEM_TAG, PersistentDataType.STRING);
        String arg = pdc.get(LemonDuels.KIT_TAG, PersistentDataType.STRING);
        if (id == null) return;
        boolean shift = e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT;

        switch (h.type) {
            case "admin-main" -> handleMain(p, id, shift);
            case "admin-kits" -> handleKits(p, id, arg, e.getClick());
            case "admin-arenas" -> handleArenas(p, id, arg, shift);
            case "admin-settings" -> handleSettings(p, id, arg);
        }
    }

    private void handleMain(Player p, String id, boolean shift) {
        switch (id) {
            case "build-pack" -> {
                p.closeInventory();
                LemonDuels.msg(p, "Building Christmas spawn + kit arenas… (watch the area around world spawn)");
                plugin.arenas.buildStarterPack(() -> { LemonDuels.msg(p, "Starter pack built! 🎄"); plugin.giveHotbarIfLobby(p); });
            }
            case "open-kits" -> openKits(p);
            case "open-arenas" -> openArenas(p);
            case "open-server-settings" -> openServerSettings(p);
            case "broadcast" -> plugin.gui.prompt(p, "Broadcast message:", text -> {
                Bukkit.broadcast(Component.text("📢 SodiumPvP: " + text, NamedTextColor.GOLD));
                openMain(p);
            });
            case "restart" -> {
                if (!shift) { LemonDuels.msg(p, "Shift-click the Restart button to confirm."); return; }
                LemonDuels.msg(p, "Restarting server…");
                Bukkit.broadcast(Component.text("SodiumPvP restarting… see you in a moment! 🎄", NamedTextColor.RED));
                Bukkit.getScheduler().runTaskLater(plugin, Bukkit::shutdown, 60L);
            }
            case "reload-config" -> { plugin.reloadConfig(); LemonDuels.msg(p, "config.yml reloaded."); openMain(p); }
            case "close" -> p.closeInventory();
        }
    }

    private static final Material[] KIT_ICONS = {
            Material.DIAMOND_SWORD, Material.BOW, Material.IRON_AXE, Material.POTION,
            Material.NETHERITE_SWORD, Material.TRIDENT, Material.CROSSBOW, Material.MACE
    };

    private void handleKits(Player p, String id, String arg, ClickType click) {
        if (id.equals("back")) { openMain(p); return; }
        if (!id.equals("kit-edit") || arg == null) return;
        boolean shift = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
        if (shift) {
            boolean now = !Kits.enabled(plugin, arg);
            plugin.getConfig().set("kits." + arg + ".enabled", now);
            plugin.saveConfig();
            LemonDuels.msg(p, "Kit " + Kits.display(plugin, arg) + " " + (now ? "enabled" : "disabled") + ".");
            openKits(p);
        } else if (click == ClickType.MIDDLE) {
            Material cur = Kits.icon(plugin, arg);
            int idx = 0;
            for (int i = 0; i < KIT_ICONS.length; i++) if (KIT_ICONS[i] == cur) idx = i;
            Material next = KIT_ICONS[(idx + 1) % KIT_ICONS.length];
            plugin.getConfig().set("kits." + arg + ".icon", next.name());
            plugin.saveConfig();
            LemonDuels.msg(p, "Kit icon → " + next.name());
            openKits(p);
        } else {
            plugin.gui.prompt(p, "New display name for kit '" + arg + "' (current: " + Kits.display(plugin, arg) + "):", text -> {
                plugin.getConfig().set("kits." + arg + ".display", text);
                plugin.saveConfig();
                LemonDuels.msg(p, "Kit renamed to '" + text + "'.");
                openKits(p);
            });
        }
    }

    private void handleArenas(Player p, String id, String arg, boolean shift) {
        switch (id) {
            case "arena-build" -> {
                p.closeInventory();
                Location c = p.getLocation().clone();
                LemonDuels.msg(p, "Building " + Kits.display(plugin, arg) + " arena here…");
                plugin.arenas.buildKitArena(c, arg, () -> LemonDuels.msg(p, Kits.display(plugin, arg) + " arena built! 🎄"));
            }
            case "set-lobby" -> { plugin.duels.saveLocation("lobby", p.getLocation()); LemonDuels.msg(p, "Lobby spawn set here."); openArenas(p); }
            case "arena-info" -> {
                Arenas.Arena found = null;
                for (var a : plugin.arenas.all()) if (a.id.equals(arg)) found = a;
                if (found == null) { openArenas(p); return; }
                if (shift) {
                    if (found.busy) { LemonDuels.msg(p, "Arena is in use by a duel — cannot delete."); return; }
                    plugin.arenas.delete(found);
                    LemonDuels.msg(p, "Arena " + found.id + " deleted.");
                    openArenas(p);
                } else {
                    p.closeInventory();
                    p.teleport(found.one);
                    LemonDuels.msg(p, "Teleported to arena " + found.id + " spawn 1.");
                }
            }
        }
    }

    private void handleSettings(Player p, String id, String arg) {
        if (id.equals("back")) { openMain(p); return; }
        if (id.equals("toggle-theme")) {
            boolean now = !plugin.getConfig().getBoolean("christmas.enabled", true);
            plugin.getConfig().set("christmas.enabled", now);
            plugin.saveConfig();
            LemonDuels.msg(p, "Christmas theme " + (now ? "enabled 🎄" : "disabled") + ".");
            openServerSettings(p);
            return;
        }
        if (id.equals("edit-motd")) {
            plugin.gui.prompt(p, "New MOTD (saved to config; also update server.properties):", text -> {
                plugin.getConfig().set("server.motd", text);
                plugin.saveConfig();
                LemonDuels.msg(p, "MOTD saved to config. Also set it in server.properties + restart for the server list.");
                openServerSettings(p);
            });
            return;
        }
        if (id.equals("num-setting") && arg != null) {
            plugin.gui.prompt(p, "New value for " + arg + " (current: " + plugin.getConfig().getInt(arg, 0) + "):", text -> {
                try {
                    int v = Integer.parseInt(text);
                    plugin.getConfig().set(arg, v);
                    plugin.saveConfig();
                    LemonDuels.msg(p, arg + " set to " + v + ".");
                } catch (NumberFormatException ex) {
                    LemonDuels.msg(p, "Not a number — cancelled.");
                }
                openServerSettings(p);
            });
        }
    }
}
