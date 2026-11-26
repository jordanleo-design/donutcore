package com.donutcore;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /shop - category GUI loaded from shop.yml. */
public final class ShopManager implements Listener, CommandExecutor, TabCompleter {

    public static final class Entry {
        final ItemStack product;
        final double buy;
        final int amount;

        Entry(ItemStack product, double buy, int amount) {
            this.product = product;
            this.buy = buy;
            this.amount = amount;
        }
    }

    public static final class Category {
        final String id;
        String title = "";
        Material icon = Material.CHEST;
        int slot = 11;
        List<String> lore = new ArrayList<>();
        final List<Entry> items = new ArrayList<>();

        Category(String id) {
            this.id = id;
        }
    }

    public static final class Holder implements InventoryHolder {
        final Category category; // null = main menu
        final int page;
        Inventory inventory;

        Holder(Category category, int page) {
            this.category = category;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int PAGE_SIZE = 45;

    private final DonutCore plugin;
    private final Map<String, Category> categories = new LinkedHashMap<>();
    private final Map<Material, Double> sellPrices = new EnumMap<>(Material.class);

    public ShopManager(DonutCore plugin) {
        this.plugin = plugin;
    }

    // ================================================================ loading

    public void load() {
        categories.clear();
        sellPrices.clear();
        File f = new File(plugin.getDataFolder(), "shop.yml");
        if (!f.exists()) plugin.saveResource("shop.yml", false);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection cs = y.getConfigurationSection("categories");
        if (cs == null) {
            plugin.getLogger().warning("shop.yml has no 'categories' section!");
            return;
        }
        double ratio = plugin.getConfig().getDouble("shop.sell-ratio", 0.3);
        int total = 0;
        for (String id : cs.getKeys(false)) {
            ConfigurationSection c = cs.getConfigurationSection(id);
            if (c == null) continue;
            Category cat = new Category(id);
            cat.title = c.getString("title", id);
            Material icon = Material.matchMaterial(c.getString("icon", "CHEST"));
            cat.icon = icon == null ? Material.CHEST : icon;
            cat.slot = c.getInt("slot", 11);
            cat.lore = c.getStringList("lore");
            for (String line : c.getStringList("items")) {
                Entry e = parse(line, id, ratio);
                if (e != null) {
                    cat.items.add(e);
                    total++;
                }
            }
            categories.put(id.toLowerCase(Locale.ROOT), cat);
        }
        plugin.getLogger().info("Shop loaded: " + categories.size() + " categories, " + total + " items, "
                + sellPrices.size() + " sellable materials.");
    }

    private Entry parse(String line, String cat, double ratio) {
        String[] t = line.trim().split("\\s+");
        if (t.length < 2) return null;
        Material m = Material.matchMaterial(t[0]);
        if (m == null || !m.isItem() || m.isAir()) {
            plugin.getLogger().warning("[shop:" + cat + "] unknown item '" + t[0] + "' - skipped");
            return null;
        }
        double price = Text.parseAmount(t[1]);
        if (price < 0) {
            plugin.getLogger().warning("[shop:" + cat + "] bad price in '" + line + "' - skipped");
            return null;
        }
        ItemStack item = new ItemStack(m);
        double sell = -1;
        int amount = 1;
        boolean plain = true;
        for (int i = 2; i < t.length; i++) {
            String tok = t[i];
            String low = tok.toLowerCase(Locale.ROOT);
            if (low.startsWith("sell=")) {
                sell = Text.parseAmount(tok.substring(5));
            } else if (low.startsWith("amount=")) {
                try {
                    amount = Math.max(1, Integer.parseInt(tok.substring(7)));
                } catch (NumberFormatException ignored) { }
            } else if (low.startsWith("potion=")) {
                PotionType type = Text.potionType(tok.substring(7));
                if (type == null || !(item.getItemMeta() instanceof PotionMeta pm)) {
                    plugin.getLogger().warning("[shop:" + cat + "] bad potion in '" + line + "' - skipped");
                    return null;
                }
                pm.setBasePotionType(type);
                item.setItemMeta(pm);
                plain = false;
            } else if (tok.contains(":")) {
                ItemMeta meta = item.getItemMeta();
                for (String part : tok.split(",")) {
                    String[] kv = part.split(":");
                    Enchantment ench = Text.enchantment(kv[0]);
                    int level;
                    try {
                        level = kv.length > 1 ? Integer.parseInt(kv[1]) : 1;
                    } catch (NumberFormatException ex) {
                        level = 1;
                    }
                    if (ench == null) {
                        plugin.getLogger().warning("[shop:" + cat + "] unknown enchantment '" + kv[0] + "' in '" + line + "'");
                        continue;
                    }
                    meta.addEnchant(ench, level, true);
                }
                item.setItemMeta(meta);
                plain = false;
            }
        }
        if (plain && sell != 0) {
            double perItem = sell >= 0 ? sell : (price / amount) * ratio;
            if (perItem > 0) sellPrices.putIfAbsent(m, perItem);
        }
        return new Entry(item, price, amount);
    }

    public Double sellPrice(Material m) {
        return sellPrices.get(m);
    }

    // ================================================================ menus

    private ItemStack filler() {
        return button(Material.BLACK_STAINED_GLASS_PANE, " ");
    }

    private ItemStack button(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.displayName(Text.item(name));
            if (lore.length > 0) meta.lore(Arrays.stream(lore).map(Text::item).toList());
        });
        return it;
    }

    private void balanceButton(Inventory inv, int slot, Player p) {
        inv.setItem(slot, button(Material.GOLD_INGOT, "<gold><bold>Your Balance",
                "<green>" + Text.money(plugin.economy().get(p.getUniqueId())),
                "<dark_gray>" + Text.full(plugin.economy().get(p.getUniqueId()))));
    }

    public void openMain(Player p) {
        Holder h = new Holder(null, 0);
        Inventory inv = Bukkit.createInventory(h, 54, Text.mm(plugin.getConfig().getString("shop.title", "Shop")));
        h.inventory = inv;
        for (int i = 0; i < 54; i++) inv.setItem(i, filler());
        for (Category c : categories.values()) {
            if (c.slot < 0 || c.slot >= 54) continue;
            List<String> lore = new ArrayList<>(c.lore);
            lore.add("");
            lore.add("<gray>" + c.items.size() + " items");
            lore.add("<yellow>Click to browse!");
            ItemStack icon = button(c.icon, c.title, lore.toArray(new String[0]));
            inv.setItem(c.slot, icon);
        }
        inv.setItem(45, button(Material.HOPPER, "<green><bold>Sell Items",
                "<gray>Drop items in and close the menu", "<gray>to cash them in.", "", "<yellow>Click to open!"));
        balanceButton(inv, 49, p);
        inv.setItem(53, button(Material.GOLD_BLOCK, "<gold><bold>Auction House",
                "<gray>Buy and sell items with", "<gray>other players.", "", "<yellow>Click to open!"));
        p.openInventory(inv);
    }

    public void open(Player p, Category cat, int page) {
        int pages = Math.max(1, (int) Math.ceil(cat.items.size() / (double) PAGE_SIZE));
        int pg = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder(cat, pg);
        Inventory inv = Bukkit.createInventory(h, 54, Text.mm(cat.title + " <dark_gray>(" + (pg + 1) + "/" + pages + ")"));
        h.inventory = inv;
        int start = pg * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < cat.items.size(); i++) {
            inv.setItem(i, display(cat.items.get(start + i)));
        }
        for (int i = 45; i < 54; i++) inv.setItem(i, filler());
        if (pg > 0) inv.setItem(45, button(Material.ARROW, "<yellow>« Previous Page", "<gray>Page " + pg + "/" + pages));
        balanceButton(inv, 47, p);
        inv.setItem(49, button(Material.BARRIER, "<red>Back", "<gray>Return to the categories."));
        inv.setItem(51, button(Material.OAK_SIGN, "<yellow><bold>How to buy",
                "<yellow>Left-Click <gray>» buy 1",
                "<yellow>Right-Click <gray>» buy 16",
                "<yellow>Shift-Click <gray>» buy 64",
                "<dark_gray>(gear is always bought one at a time)"));
        if (pg < pages - 1) inv.setItem(53, button(Material.ARROW, "<yellow>Next Page »", "<gray>Page " + (pg + 2) + "/" + pages));
        p.openInventory(inv);
    }

    private ItemStack display(Entry e) {
        ItemStack d = e.product.clone();
        d.setAmount(Math.max(1, Math.min(e.amount, d.getMaxStackSize())));
        d.editMeta(meta -> {
            List<Component> lore = new ArrayList<>();
            if (meta.hasLore() && meta.lore() != null) lore.addAll(meta.lore());
            lore.add(Component.empty());
            lore.add(Text.item("<gray>Price: <green>" + Text.money(e.buy)
                    + (e.amount > 1 ? " <dark_gray>(for " + e.amount + ")" : "")));
            if (e.product.getMaxStackSize() > 1) {
                lore.add(Text.item("<dark_gray>L: x1  R: x16  Shift: x64"));
            } else {
                lore.add(Text.item("<dark_gray>Click to buy"));
            }
            meta.lore(lore);
        });
        return d;
    }

    // ================================================================ clicks

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= 54) return;

        if (h.category == null) {
            if (raw == 45) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
                later(() -> plugin.sell().openGui(p));
                return;
            }
            if (raw == 53) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
                later(() -> plugin.auctions().open(p, false, 0));
                return;
            }
            for (Category c : categories.values()) {
                if (c.slot == raw) {
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    later(() -> open(p, c, 0));
                    return;
                }
            }
            return;
        }

        if (raw == 45 && h.page > 0) {
            later(() -> open(p, h.category, h.page - 1));
            return;
        }
        if (raw == 53 && e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.ARROW) {
            later(() -> open(p, h.category, h.page + 1));
            return;
        }
        if (raw == 49) {
            later(() -> openMain(p));
            return;
        }
        if (raw >= PAGE_SIZE) return;

        int idx = h.page * PAGE_SIZE + raw;
        if (idx >= h.category.items.size()) return;
        int qty = switch (e.getClick()) {
            case LEFT -> 1;
            case RIGHT -> 16;
            case SHIFT_LEFT, SHIFT_RIGHT -> 64;
            default -> 0;
        };
        if (qty == 0) return;
        buy(p, h.category.items.get(idx), qty);
        balanceButton(e.getInventory(), 47, p);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    private void buy(Player p, Entry e, int requested) {
        int maxStack = e.product.getMaxStackSize();
        int units = maxStack == 1 ? 1 : requested;
        int total = units * e.amount;
        double perItem = e.buy / e.amount;
        double fullCost = e.buy * units;

        if (!plugin.economy().has(p.getUniqueId(), fullCost)) {
            plugin.err(p, "You need <white>" + Text.money(fullCost) + "<red> but only have <white>"
                    + Text.money(plugin.economy().get(p.getUniqueId())) + "<red>.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
            return;
        }

        int remaining = total;
        int given = 0;
        while (remaining > 0) {
            int n = Math.min(remaining, maxStack);
            ItemStack s = e.product.clone();
            s.setAmount(n);
            Map<Integer, ItemStack> left = p.getInventory().addItem(s);
            int notFit = left.values().stream().mapToInt(ItemStack::getAmount).sum();
            given += n - notFit;
            if (notFit > 0) break;
            remaining -= n;
        }

        if (given <= 0) {
            plugin.err(p, "Your inventory is full!");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
            return;
        }
        double charge = Math.round(perItem * given * 100.0) / 100.0;
        plugin.economy().take(p.getUniqueId(), charge);
        plugin.ok(p, "Bought <white>" + given + "x " + Text.pretty(e.product.getType())
                + "<green> for <gold>" + Text.money(charge) + "<green>.");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
        if (given < total) plugin.info(p, "<yellow>Your inventory filled up - you were only charged for what fit.");
    }

    // ================================================================ command

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        if (args.length > 0) {
            Category c = categories.get(args[0].toLowerCase(Locale.ROOT));
            if (c != null) {
                open(p, c, 0);
                return true;
            }
            plugin.err(p, "Unknown category. Opening the main menu.");
        }
        openMain(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String id : categories.keySet()) if (id.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(id);
        }
        return out;
    }
}
