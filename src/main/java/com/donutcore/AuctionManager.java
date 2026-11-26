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
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** /ah - player-to-player auction house with expiry, tax and claim-back. */
public final class AuctionManager implements Listener, CommandExecutor, TabCompleter {

    static final class Listing {
        final long id;
        final UUID seller;
        final String sellerName;
        final double price;
        final long expires;
        final ItemStack item;

        Listing(long id, UUID seller, String sellerName, double price, long expires, ItemStack item) {
            this.id = id;
            this.seller = seller;
            this.sellerName = sellerName;
            this.price = price;
            this.expires = expires;
            this.item = item;
        }

        boolean expired() {
            return System.currentTimeMillis() > expires;
        }
    }

    public static final class Holder implements InventoryHolder {
        final boolean mine;
        final int page;
        final List<Listing> shown = new ArrayList<>();
        Inventory inventory;

        Holder(boolean mine, int page) {
            this.mine = mine;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int PAGE = 45;

    private final DonutCore plugin;
    private final File file;
    private final Map<Long, Listing> listings = new LinkedHashMap<>();
    private long nextId = 1;

    public AuctionManager(DonutCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "auctions.yml");
    }

    // ================================================================ persistence

    public void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        nextId = y.getLong("next-id", 1);
        ConfigurationSection sec = y.getConfigurationSection("listings");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            try {
                long id = Long.parseLong(key);
                ItemStack item = ItemStack.deserializeBytes(Base64.getDecoder().decode(s.getString("item", "")));
                listings.put(id, new Listing(id, UUID.fromString(s.getString("seller", "")),
                        s.getString("name", "Unknown"), s.getDouble("price"), s.getLong("expires"), item));
                nextId = Math.max(nextId, id + 1);
            } catch (Exception ex) {
                plugin.getLogger().warning("Skipping corrupt auction listing " + key + ": " + ex.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + listings.size() + " auction listings.");
    }

    private String serialize() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next-id", nextId);
        for (Listing l : listings.values()) {
            String k = "listings." + l.id;
            y.set(k + ".seller", l.seller.toString());
            y.set(k + ".name", l.sellerName);
            y.set(k + ".price", l.price);
            y.set(k + ".expires", l.expires);
            y.set(k + ".item", Base64.getEncoder().encodeToString(l.item.serializeAsBytes()));
        }
        return y.saveToString();
    }

    private void saveAsync() {
        String data = serialize();
        plugin.io().execute(() -> DataManager.writeAtomic(plugin, file, data));
    }

    public void saveSync() {
        DataManager.writeAtomic(plugin, file, serialize());
    }

    // ================================================================ GUI

    private ItemStack button(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.displayName(Text.item(name));
            if (lore.length > 0) {
                List<Component> l = new ArrayList<>();
                for (String s : lore) l.add(Text.item(s));
                meta.lore(l);
            }
        });
        return it;
    }

    public void open(Player p, boolean mine, int page) {
        Predicate<Listing> filter;
        if (mine) filter = l -> l.seller.equals(p.getUniqueId());
        else filter = l -> !l.expired();
        List<Listing> all = new ArrayList<>(listings.values().stream().filter(filter).toList());
        all.sort(Comparator.comparingLong((Listing l) -> l.id).reversed());

        int pages = Math.max(1, (int) Math.ceil(all.size() / (double) PAGE));
        int pg = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder(mine, pg);
        String title = mine ? "<gradient:#f7971e:#ffd200><bold>Your Listings</bold></gradient>"
                : "<gradient:#f7971e:#ffd200><bold>Auction House</bold></gradient>";
        Inventory inv = Bukkit.createInventory(h, 54, Text.mm(title + " <dark_gray>(" + (pg + 1) + "/" + pages + ")"));
        h.inventory = inv;

        int start = pg * PAGE;
        for (int i = 0; i < PAGE && start + i < all.size(); i++) {
            Listing l = all.get(start + i);
            h.shown.add(l);
            inv.setItem(i, display(l, mine));
        }
        ItemStack glass = button(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = PAGE; i < 54; i++) inv.setItem(i, glass);
        if (pg > 0) inv.setItem(45, button(Material.ARROW, "<yellow>« Previous Page"));
        if (pg < pages - 1) inv.setItem(53, button(Material.ARROW, "<yellow>Next Page »"));
        inv.setItem(48, mine
                ? button(Material.CHEST, "<yellow>All Listings", "<gray>Browse everything for sale.")
                : button(Material.ENDER_CHEST, "<yellow>Your Listings", "<gray>Cancel or collect your items."));
        long own = listings.values().stream().filter(l -> l.seller.equals(p.getUniqueId())).count();
        inv.setItem(49, button(Material.GOLD_INGOT, "<gold><bold>Your Balance",
                "<green>" + Text.money(plugin.economy().get(p.getUniqueId())),
                "<gray>Your listings: <white>" + own + "/" + plugin.getConfig().getInt("ah.max-listings", 5)));
        inv.setItem(50, button(Material.NAME_TAG, "<yellow><bold>How to sell",
                "<gray>Hold an item and run", "<white>/ah sell <price>",
                "<dark_gray>Tax: " + plugin.getConfig().getDouble("ah.tax-percent", 5) + "% on sales"));
        p.openInventory(inv);
    }

    private ItemStack display(Listing l, boolean mine) {
        ItemStack d = l.item.clone();
        d.editMeta(meta -> {
            List<Component> lore = new ArrayList<>();
            if (meta.hasLore() && meta.lore() != null) lore.addAll(meta.lore());
            lore.add(Component.empty());
            lore.add(Text.item("<gray>Price: <green>" + Text.money(l.price)));
            lore.add(Text.item("<gray>Seller: <white>" + l.sellerName));
            if (l.expired()) lore.add(Text.item("<red>Expired"));
            else lore.add(Text.item("<gray>Expires in: <yellow>" + Text.duration((l.expires - System.currentTimeMillis()) / 1000)));
            lore.add(Component.empty());
            if (mine) lore.add(Text.item(l.expired() ? "<yellow>Click to collect your item!" : "<yellow>Click to cancel & take it back!"));
            else lore.add(Text.item("<yellow>Click to buy!"));
            meta.lore(lore);
        });
        return d;
    }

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

        if (raw == 45 && h.page > 0) {
            later(() -> open(p, h.mine, h.page - 1));
            return;
        }
        if (raw == 53 && e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.ARROW) {
            later(() -> open(p, h.mine, h.page + 1));
            return;
        }
        if (raw == 48) {
            later(() -> open(p, !h.mine, 0));
            return;
        }
        if (raw >= PAGE || raw >= h.shown.size()) return;

        Listing l = h.shown.get(raw);
        if (h.mine) retrieve(p, l);
        else buy(p, l);
        later(() -> open(p, h.mine, h.page));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    // ================================================================ actions

    private void give(Player p, ItemStack item) {
        for (ItemStack left : p.getInventory().addItem(item).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
    }

    private String describe(ItemStack it) {
        return it.getAmount() + "x " + Text.pretty(it.getType());
    }

    private void buy(Player p, Listing l) {
        if (!listings.containsKey(l.id) || l.expired()) {
            plugin.err(p, "That listing is no longer available.");
            return;
        }
        if (l.seller.equals(p.getUniqueId())) {
            plugin.err(p, "That's your own listing - use <white>Your Listings<red> to take it back.");
            return;
        }
        if (!plugin.economy().take(p.getUniqueId(), l.price)) {
            plugin.err(p, "You need <white>" + Text.money(l.price) + "<red> to buy that.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
            return;
        }
        listings.remove(l.id);
        double tax = Math.max(0, plugin.getConfig().getDouble("ah.tax-percent", 5)) / 100.0;
        double payout = Math.round(l.price * (1 - tax) * 100.0) / 100.0;
        plugin.economy().add(l.seller, payout);
        give(p, l.item.clone());
        plugin.ok(p, "Bought <white>" + describe(l.item) + "<green> for <gold>" + Text.money(l.price) + "<green>.");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        Player seller = Bukkit.getPlayer(l.seller);
        if (seller != null) {
            plugin.ok(seller, "<white>" + p.getName() + " <green>bought your <white>" + describe(l.item)
                    + "<green>! You received <gold>" + Text.money(payout) + "<green>.");
            seller.playSound(seller.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        }
        saveAsync();
    }

    private void retrieve(Player p, Listing l) {
        if (listings.remove(l.id) == null) {
            plugin.err(p, "That listing is already gone.");
            return;
        }
        give(p, l.item.clone());
        plugin.ok(p, (l.expired() ? "Collected " : "Cancelled and returned ") + "<white>" + describe(l.item) + "<green>.");
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1f);
        saveAsync();
    }

    private void sell(Player p, String[] args) {
        if (args.length < 2) {
            plugin.err(p, "Usage: /ah sell <price>  <dark_gray>(e.g. 1500, 2.5k, 1m)");
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            plugin.err(p, "Hold the item you want to sell.");
            return;
        }
        double price = Text.parseAmount(args[1]);
        double min = plugin.getConfig().getDouble("ah.min-price", 1);
        double max = plugin.getConfig().getDouble("ah.max-price", 1e12);
        if (price < min || price > max) {
            plugin.err(p, "Price must be between <white>" + Text.money(min) + "<red> and <white>" + Text.money(max) + "<red>.");
            return;
        }
        long own = listings.values().stream().filter(l -> l.seller.equals(p.getUniqueId())).count();
        int limit = plugin.getConfig().getInt("ah.max-listings", 5);
        if (own >= limit) {
            plugin.err(p, "You already have <white>" + limit + "<red> listings. Collect or cancel some first.");
            return;
        }
        ItemStack copy = hand.clone();
        p.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        long hours = Math.max(1, plugin.getConfig().getLong("ah.duration-hours", 48));
        Listing l = new Listing(nextId++, p.getUniqueId(), p.getName(), price,
                System.currentTimeMillis() + hours * 3_600_000L, copy);
        listings.put(l.id, l);
        saveAsync();
        plugin.ok(p, "Listed <white>" + describe(copy) + "<green> for <gold>" + Text.money(price)
                + "<green> for <white>" + hours + "h<green>.");
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.5f);
    }

    // ================================================================ command

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        if (args.length == 0) {
            open(p, false, 0);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "sell", "list" -> sell(p, args);
            case "mine", "my" -> open(p, true, 0);
            default -> plugin.err(p, "Usage: /ah, /ah sell <price>, /ah mine");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("sell", "mine")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }
}
