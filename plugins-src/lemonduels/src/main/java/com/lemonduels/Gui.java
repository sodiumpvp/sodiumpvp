package com.lemonduels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Hotbar items, kit pickers, Stats, Settings, and chat-input prompts. All Christmas-themed. */
final class Gui implements Listener {
    static final class Holder implements InventoryHolder {
        final String type; String arg1, arg2;
        Inventory inv;
        Holder(String type) { this.type = type; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final LemonDuels plugin;
    private final Map<UUID, Consumer<String>> chatInput = new HashMap<>();

    Gui(LemonDuels plugin) { this.plugin = plugin; }

    // ---------- item helpers ----------
    ItemStack tagged(Material mat, String name, NamedTextColor color, String id, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color));
        meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, PersistentDataType.STRING, id);
        if (lore.length > 0) {
            List<Component> lines = new ArrayList<>();
            for (String l : lore) lines.add(Component.text(l, NamedTextColor.GRAY));
            meta.lore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack kitItem(String kit, ModeLabel label) {
        ItemStack item = new ItemStack(Kits.icon(plugin, kit));
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(Kits.display(plugin, kit), oColor(label)));
        meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, PersistentDataType.STRING, "kit");
        meta.getPersistentDataContainer().set(LemonDuels.KIT_TAG, PersistentDataType.STRING, kit);
        int inFfa = label == null ? 0 : plugin.duels.ffaCount(kit);
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(label == null ? "Free-for-all — last kit standing wins coins on every kill"
                : label == ModeLabel.RANKED ? "Ranked match — ELO at stake (" + plugin.getConfig().getInt("elo-change", 16) + " swing)"
                : "Casual match — no ELO lost, coins for winning", NamedTextColor.GRAY));
        if (label == null && inFfa > 0) lore.add(Component.text(inFfa + " player(s) in this FFA right now", NamedTextColor.YELLOW));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    enum ModeLabel { RANKED, UNRANKED }
    private static NamedTextColor oColor(ModeLabel l) { return l == ModeLabel.RANKED ? NamedTextColor.GOLD : NamedTextColor.GREEN; }

    // ---------- hotbar ----------
    void giveHotbar(Player p) {
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, tagged(Material.IRON_SWORD, "Unranked Duels", NamedTextColor.GREEN, "open-unranked", "Click to play a casual duel"));
        inv.setItem(1, tagged(Material.DIAMOND_SWORD, "Ranked Duels", NamedTextColor.GOLD, "open-ranked", "Click to climb the ELO ladder"));
        inv.setItem(2, tagged(Material.BOW, "FFA", NamedTextColor.AQUA, "open-ffa", "Click to enter free-for-all"));
        inv.setItem(3, tagged(Material.BEACON, "Tournaments", NamedTextColor.GOLD, "open-tournaments", "24/7 Sword + Diamond SMP brackets. Click to enter!"));
        inv.setItem(4, tagged(Material.PLAYER_HEAD, "Stats", NamedTextColor.WHITE, "open-stats", "Click to view stats & leaderboard"));
        inv.setItem(7, tagged(Material.COMPARATOR, "Settings", NamedTextColor.YELLOW, "open-settings", "Click to change your settings"));
        if (p.isOp() || p.hasPermission(LemonDuels.ADMIN_PERM))
            inv.setItem(8, tagged(Material.NETHER_STAR, "Admin Panel", NamedTextColor.RED, "open-admin", "Operators only"));
        p.setHealth(p.getMaxHealth()); p.setFoodLevel(20);
    }

    // ---------- menus ----------
    private Inventory open(Player p, String type, String title, int rows) {
        Holder h = new Holder(type);
        Inventory inv = Bukkit.createInventory(h, rows * 9, Component.text(title, NamedTextColor.DARK_RED));
        h.inv = inv;
        return inv;
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = tagged(Material.GREEN_STAINED_GLASS_PANE, " ", NamedTextColor.DARK_GREEN, "border");
        for (int i = 0; i < inv.getSize(); i++)
            if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
    }

    void openKitMenu(Player p, DuelManager.Mode mode) {
        Inventory inv = open(p, mode == DuelManager.Mode.RANKED ? "ranked" : "unranked",
                mode == DuelManager.Mode.RANKED ? "🎄 Ranked Duels — pick a kit" : "🎄 Unranked Duels — pick a kit", 3);
        fillBorder(inv);
        var kits = Kits.enabledNames(plugin);
        ModeLabel label = mode == DuelManager.Mode.RANKED ? ModeLabel.RANKED : ModeLabel.UNRANKED;
        for (int i = 0; i < kits.size() && i < 14; i++) inv.setItem(10 + i + (i >= 7 ? 2 : 0), kitItem(kits.get(i), label));
        if (kits.isEmpty()) inv.setItem(13, tagged(Material.BARRIER, "No kits enabled", NamedTextColor.RED, "none", "Ask an admin in /sodiumadmin"));
        inv.setItem(22, tagged(Material.BARRIER, "Leave Queue", NamedTextColor.RED, "leave-queue"));
        p.openInventory(inv);
        if (plugin.settings.get(p, Settings.Option.SOUNDS)) p.playSound(p.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    void openFfaMenu(Player p) {
        Inventory inv = open(p, "ffa", "🎄 FFA — pick a kit", 3);
        fillBorder(inv);
        var kits = Kits.enabledNames(plugin);
        for (int i = 0; i < kits.size() && i < 14; i++) inv.setItem(10 + i + (i >= 7 ? 2 : 0), kitItem(kits.get(i), null));
        if (kits.isEmpty()) inv.setItem(13, tagged(Material.BARRIER, "No kits enabled", NamedTextColor.RED, "none"));
        p.openInventory(inv);
    }

    void openTournaments(Player p) {
        Inventory inv = open(p, "tournaments", "🏆 24/7 Tournaments", 3);
        fillBorder(inv);
        int slot = plugin.tournaments.byId.size() == 1 ? 13 : 10;
        if (plugin.tournaments.byId.isEmpty()) {
            inv.setItem(13, tagged(Material.BARRIER, "No tournaments enabled", NamedTextColor.RED, "none", "An admin enables them in config.yml → tournaments"));
        }
        for (Tournaments.T t : plugin.tournaments.byId.values()) {
            boolean entered = t.entrants.contains(p.getUniqueId());
            Material icon = t.id.equals("smp") ? Material.DIAMOND_CHESTPLATE : Material.DIAMOND_SWORD;
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(t.display, NamedTextColor.GOLD));
            meta.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, PersistentDataType.STRING, "tournament");
            meta.getPersistentDataContainer().set(LemonDuels.KIT_TAG, PersistentDataType.STRING, t.id);
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text(plugin.tournaments.statusLine(t), NamedTextColor.YELLOW));
            lore.add(Component.text("Kit: " + Kits.display(plugin, t.kit) + " · 24/7 single-elimination", NamedTextColor.GRAY));
            lore.add(Component.text(plugin.getConfig().getInt("tournaments.coins-winner", 1000) + " coins to the champion!", NamedTextColor.GRAY));
            lore.add(Component.text(entered ? "You're entered! Click to leave." : "Click to enter", entered ? NamedTextColor.GREEN : NamedTextColor.WHITE));
            meta.lore(lore);
            item.setItemMeta(meta);
            inv.setItem(slot, item);
            slot += 9; // one tournament per row
        }
        inv.setItem(22, tagged(Material.ARROW, "Back", NamedTextColor.WHITE, "goto-lobby-items"));
        p.openInventory(inv);
    }

    void openStats(Player p, UUID targetId, String targetName) {
        Inventory inv = open(p, "stats", "🎄 Stats — " + targetName, 4);
        fillBorder(inv);
        plugin.stats.touch(p);
        String b = targetId.toString();
        int elo = plugin.stats.get(targetId, "elo", 1000);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta hm = head.getItemMeta();
        hm.displayName(Component.text(targetName, NamedTextColor.GOLD));
        List<Component> lore = new ArrayList<>(List.of(
                Component.text("ELO: " + elo + " (" + plugin.stats.rankTitle(elo) + ")", NamedTextColor.YELLOW),
                Component.text("Wins: " + plugin.stats.get(targetId, "wins", 0)
                        + "  Losses: " + plugin.stats.get(targetId, "losses", 0), NamedTextColor.GRAY),
                Component.text("Ranked W/L: " + plugin.stats.get(targetId, "ranked-wins", 0) + "/" + plugin.stats.get(targetId, "ranked-losses", 0), NamedTextColor.GRAY),
                Component.text("Unranked W/L: " + plugin.stats.get(targetId, "unranked-wins", 0) + "/" + plugin.stats.get(targetId, "unranked-losses", 0), NamedTextColor.GRAY),
                Component.text("Best streak: " + plugin.stats.get(targetId, "best-streak", 0), NamedTextColor.GRAY),
                Component.text("FFA K/D: " + plugin.stats.get(targetId, "ffa-kills", 0) + "/" + plugin.stats.get(targetId, "ffa-deaths", 0), NamedTextColor.GRAY),
                Component.text("Coins: " + plugin.stats.get(targetId, "coins", 0), NamedTextColor.GOLD)));
        hm.lore(lore);
        head.setItemMeta(hm);
        inv.setItem(4, head);
        // Top 5 leaderboard skulls
        var top = plugin.stats.top(5);
        for (int i = 0; i < top.size(); i++) {
            var r = top.get(i);
            ItemStack s = new ItemStack(Material.PLAYER_HEAD);
            ItemMeta m = s.getItemMeta();
            m.displayName(Component.text("#" + (i + 1) + " " + r.name(), NamedTextColor.GOLD));
            m.lore(List.of(Component.text("ELO: " + r.elo(), NamedTextColor.YELLOW)));
            m.getPersistentDataContainer().set(LemonDuels.ITEM_TAG, PersistentDataType.STRING, "top-player");
            m.getPersistentDataContainer().set(LemonDuels.KIT_TAG, PersistentDataType.STRING, r.id().toString());
            s.setItemMeta(m);
            inv.setItem(19 + i * 2, s);
        }
        inv.setItem(31, tagged(Material.ARROW, "Back", NamedTextColor.WHITE, "goto-lobby-items"));
        p.openInventory(inv);
    }

    void openSettingsMenu(Player p) {
        Inventory inv = open(p, "settings", "🎄 Settings", 3);
        fillBorder(inv);
        int slot = 10;
        for (Settings.Option o : Settings.Option.values()) {
            boolean on = plugin.settings.get(p, o);
            ItemStack item = tagged(on ? Material.LIME_DYE : Material.GRAY_DYE, o.label, on ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                    "setting", o.desc, "Currently: " + (on ? "ON" : "OFF"), "Click to toggle");
            ItemMeta sm = item.getItemMeta();
            sm.getPersistentDataContainer().set(LemonDuels.KIT_TAG, PersistentDataType.STRING, o.name());
            item.setItemMeta(sm);
            inv.setItem(slot++, item);
        }
        p.openInventory(inv);
    }

    // ---------- chat input ----------
    void prompt(Player p, String question, Consumer<String> answer) {
        chatInput.put(p.getUniqueId(), answer);
        p.closeInventory();
        LemonDuels.msg(p, question);
        LemonDuels.msg(p, "Type your answer in chat (or 'cancel').");
    }

    @EventHandler public void onChat(AsyncPlayerChatEvent e) {
        Consumer<String> c = chatInput.remove(e.getPlayer().getUniqueId());
        if (c == null) return;
        e.setCancelled(true);
        String text = e.getMessage().trim();
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!text.equalsIgnoreCase("cancel")) c.accept(text);
            else LemonDuels.msg(p, "Cancelled.");
        });
    }

    // ---------- events ----------
    @EventHandler public void onInteract(PlayerInteractEvent e) {
        if (!e.getAction().name().contains("RIGHT_CLICK")) return;
        ItemStack held = e.getItem();
        if (held == null || !held.hasItemMeta()) return;
        String id = held.getItemMeta().getPersistentDataContainer().get(LemonDuels.ITEM_TAG, PersistentDataType.STRING);
        if (id == null) return;
        Player p = e.getPlayer();
        e.setCancelled(true);
        switch (id) {
            case "open-unranked" -> openKitMenu(p, DuelManager.Mode.UNRANKED);
            case "open-ranked" -> openKitMenu(p, DuelManager.Mode.RANKED);
            case "open-ffa" -> openFfaMenu(p);
            case "open-tournaments" -> openTournaments(p);
            case "open-stats" -> openStats(p, p.getUniqueId(), p.getName());
            case "open-settings" -> openSettingsMenu(p);
            case "open-admin" -> plugin.adminGui.openMain(p);
            case "leave-duel" -> plugin.duels.forfeit(p);
            case "leave-ffa" -> plugin.duels.leaveFfa(p, false);
            case "leave-queue" -> { plugin.duels.dequeue(p); LemonDuels.msg(p, "Left the queue."); plugin.giveHotbarIfLobby(p); p.closeInventory(); }
        }
    }

    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        ItemStack it = e.getItemDrop().getItemStack();
        if (it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(LemonDuels.ITEM_TAG, PersistentDataType.STRING))
            e.setCancelled(true);
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String id = clicked.getItemMeta().getPersistentDataContainer().get(LemonDuels.ITEM_TAG, PersistentDataType.STRING);
        if (id == null) return;
        switch (h.type) {
            case "unranked", "ranked" -> {
                if (id.equals("kit")) {
                    String kit = clicked.getItemMeta().getPersistentDataContainer().get(LemonDuels.KIT_TAG, PersistentDataType.STRING);
                    plugin.duels.queue(p, kit, h.type.equals("ranked") ? DuelManager.Mode.RANKED : DuelManager.Mode.UNRANKED);
                    p.closeInventory();
                } else if (id.equals("leave-queue")) { plugin.duels.dequeue(p); LemonDuels.msg(p, "Left the queue."); p.closeInventory(); }
            }
            case "ffa" -> {
                if (id.equals("kit")) {
                    String kit = clicked.getItemMeta().getPersistentDataContainer().get(LemonDuels.KIT_TAG, PersistentDataType.STRING);
                    if (plugin.duels.busy(p)) { LemonDuels.msg(p, "Leave your current match first."); return; }
                    plugin.duels.joinFfa(p, kit);
                    p.closeInventory();
                }
            }
            case "stats" -> {
                if (id.equals("top-player")) {
                    String uid = clicked.getItemMeta().getPersistentDataContainer().get(LemonDuels.KIT_TAG, PersistentDataType.STRING);
                    var off = Bukkit.getOfflinePlayer(UUID.fromString(uid));
                    openStats(p, UUID.fromString(uid), off.getName() == null ? "Player" : off.getName());
                }
            }
            case "settings" -> {
                if (id.equals("setting")) {
                    String name = clicked.getItemMeta().getPersistentDataContainer().get(LemonDuels.KIT_TAG, PersistentDataType.STRING);
                    var opt = Settings.Option.valueOf(name);
                    boolean v = plugin.settings.toggle(p, opt);
                    LemonDuels.msg(p, opt.label + ": " + (v ? "ON" : "OFF"));
                    if (opt == Settings.Option.SCOREBOARD && !v) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    plugin.refreshScoreboard(p);
                    openSettingsMenu(p);
                }
            }
            case "tournaments" -> {
                if (id.equals("tournament")) {
                    String tid = clicked.getItemMeta().getPersistentDataContainer().get(LemonDuels.KIT_TAG, PersistentDataType.STRING);
                    plugin.tournaments.toggleJoin(p, tid);
                    openTournaments(p);
                } else if (id.equals("goto-lobby-items")) { p.closeInventory(); plugin.giveHotbarIfLobby(p); }
            }
            case "goto-lobby-items" -> { p.closeInventory(); plugin.giveHotbarIfLobby(p); }
        }
        if (id.equals("back")) plugin.adminGui.openMain(p);
    }
}
