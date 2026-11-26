package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /sell (GUI), /sell hand, /sell all and /worth. */
public final class SellManager implements Listener, CommandExecutor, TabCompleter {

    public static final class Holder implements InventoryHolder {
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int SELL_SLOTS = 45;
    private static final int INFO_SLOT = 49;

    private final DonutCore plugin;

    public SellManager(DonutCore plugin) {
        this.plugin = plugin;
    }

    // ---------------------------------------------------------------- pricing

    /** Total sell value of the stack (0 = not sellable). */
    public double priceOf(ItemStack it) {
        if (it == null || it.getType().isAir()) return 0;
        Double base = plugin.shop().sellPrice(it.getType());
        if (base == null) return 0;
        if (it.hasItemMeta()) {
            ItemMeta m = it.getItemMeta();
            if (m.hasEnchants() || m.hasDisplayName() || m.hasLore()
                    || m instanceof BlockStateMeta || m instanceof BundleMeta
                    || (m instanceof Damageable d && d.hasDamage())) {
                return 0;
            }
        }
        return base * it.getAmount();
    }

    // ---------------------------------------------------------------- GUI

    public void openGui(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 54, Text.mm("<gradient:#43e97b:#38f9d7><bold>Sell Items</bold></gradient> <dark_gray>- close to sell"));
        h.inventory = inv;
        ItemStack glass = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
        glass.editMeta(m -> m.displayName(Text.item(" ")));
        for (int i = SELL_SLOTS; i < 54; i++) inv.setItem(i, glass);
        updateInfo(inv);
        p.openInventory(inv);
    }

    private void updateInfo(Inventory inv) {
        double total = 0;
        for (int i = 0; i < SELL_SLOTS; i++) total += priceOf(inv.getItem(i));
        double t = total;
        ItemStack info = new ItemStack(Material.EMERALD);
        info.editMeta(m -> {
            m.displayName(Text.item("<green><bold>Total Value: <gold>" + Text.money(t)));
            m.lore(List.of(
                    Text.item("<gray>Place items in the top area."),
                    Text.item("<gray>Close this menu to <green>sell<gray> them."),
                    Text.item("<dark_gray>Unsellable items are returned.")));
        });
        inv.setItem(INFO_SLOT, info);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        int raw = e.getRawSlot();
        if ((raw >= SELL_SLOTS && raw < 54) || e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        Inventory inv = e.getInventory();
        Bukkit.getScheduler().runTask(plugin, () -> updateInfo(inv));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        for (int s : e.getRawSlots()) {
            if (s >= SELL_SLOTS && s < 54) {
                e.setCancelled(true);
                return;
            }
        }
        Inventory inv = e.getInventory();
        Bukkit.getScheduler().runTask(plugin, () -> updateInfo(inv));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        if (!(e.getPlayer() instanceof Player p)) return;
        Inventory inv = e.getInventory();
        double total = 0;
        int count = 0;
        List<ItemStack> returns = new ArrayList<>();
        for (int i = 0; i < SELL_SLOTS; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            double v = priceOf(it);
            if (v > 0) {
                total += v;
                count += it.getAmount();
            } else {
                returns.add(it);
            }
            inv.setItem(i, null);
        }
        for (ItemStack r : returns) {
            for (ItemStack left : p.getInventory().addItem(r).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
        if (total > 0) payout(p, total, count);
        else if (!returns.isEmpty()) plugin.info(p, "<yellow>Nothing in there could be sold - your items were returned.");
    }

    private void payout(Player p, double total, int count) {
        plugin.economy().add(p.getUniqueId(), total);
        plugin.ok(p, "Sold <white>" + count + " item" + (count == 1 ? "" : "s") + " <green>for <gold>" + Text.money(total) + "<green>.");
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.5f);
    }

    // ---------------------------------------------------------------- commands

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        PlayerInventory inv = p.getInventory();

        if (cmd.getName().equalsIgnoreCase("worth")) {
            ItemStack hand = inv.getItemInMainHand();
            double v = priceOf(hand);
            if (v <= 0) plugin.err(p, "That item can't be sold.");
            else plugin.info(p, "That stack is worth <gold>" + Text.money(v) + "<gray> (<white>" + Text.money(v / hand.getAmount()) + "<gray> each).");
            return true;
        }

        if (args.length == 0) {
            openGui(p);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "hand" -> {
                ItemStack hand = inv.getItemInMainHand();
                double v = priceOf(hand);
                if (v <= 0) {
                    plugin.err(p, "That item can't be sold.");
                    return true;
                }
                int amount = hand.getAmount();
                inv.setItemInMainHand(new ItemStack(Material.AIR));
                payout(p, v, amount);
            }
            case "all" -> {
                double total = 0;
                int count = 0;
                for (int i = 0; i < 36; i++) {
                    ItemStack it = inv.getItem(i);
                    double v = priceOf(it);
                    if (v > 0) {
                        total += v;
                        count += it.getAmount();
                        inv.setItem(i, null);
                    }
                }
                if (total <= 0) plugin.err(p, "You have nothing sellable in your inventory.");
                else payout(p, total, count);
            }
            default -> plugin.err(p, "Usage: /sell [hand|all]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (cmd.getName().equalsIgnoreCase("sell") && args.length == 1) {
            for (String s : List.of("hand", "all")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }
}
