package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/** /rtp - dimension picker GUI + async safe-location search. */
public final class RtpManager implements Listener, CommandExecutor, TabCompleter {

    public record Region(String id, String display, String world, Material icon, int slot, int min, int max) {}

    public static final class Holder implements InventoryHolder {
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final Set<Material> UNSAFE = EnumSet.of(
            Material.LAVA, Material.WATER, Material.MAGMA_BLOCK, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.FIRE, Material.SOUL_FIRE, Material.CACTUS, Material.POWDER_SNOW, Material.SWEET_BERRY_BUSH,
            Material.WITHER_ROSE, Material.POINTED_DRIPSTONE, Material.BEDROCK, Material.TNT, Material.COBWEB,
            Material.BUBBLE_COLUMN);

    private final DonutCore plugin;
    private final Map<String, Region> regions = new LinkedHashMap<>();
    private final Set<UUID> searching = new HashSet<>();

    public RtpManager(DonutCore plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        regions.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("rtp.regions");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection r = sec.getConfigurationSection(id);
            if (r == null) continue;
            Material icon = Material.matchMaterial(r.getString("icon", "GRASS_BLOCK"));
            regions.put(id.toLowerCase(Locale.ROOT), new Region(
                    id.toLowerCase(Locale.ROOT),
                    r.getString("display", id),
                    r.getString("world", "world"),
                    icon == null ? Material.GRASS_BLOCK : icon,
                    r.getInt("slot", 13),
                    r.getInt("min", 500),
                    r.getInt("max", 5000)));
        }
    }

    // ================================================================ GUI

    private void openGui(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 27, Text.mm("<gradient:#43e97b:#38f9d7><bold>Random Teleport</bold></gradient>"));
        h.inventory = inv;
        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        glass.editMeta(m -> m.displayName(Text.item(" ")));
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);
        for (Region r : regions.values()) {
            boolean exists = Bukkit.getWorld(r.world()) != null;
            ItemStack it = new ItemStack(exists ? r.icon() : Material.BARRIER);
            it.editMeta(m -> {
                m.displayName(Text.item(r.display()));
                if (exists) {
                    m.lore(List.of(
                            Text.item("<gray>Range: <white>" + Text.compact(r.min()) + " - " + Text.compact(r.max()) + " blocks"),
                            Text.item(""),
                            Text.item("<yellow>Click to teleport!")));
                } else {
                    m.lore(List.of(Text.item("<red>This dimension is unavailable.")));
                }
            });
            if (r.slot() >= 0 && r.slot() < 27) inv.setItem(r.slot(), it);
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getRawSlot() < 0 || e.getRawSlot() >= 27) return;
        for (Region r : regions.values()) {
            if (r.slot() == e.getRawSlot()) {
                Bukkit.getScheduler().runTask(plugin, () -> start(p, r));
                return;
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        searching.remove(e.getPlayer().getUniqueId());
    }

    // ================================================================ command

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        if (args.length > 0) {
            Region r = regions.get(args[0].toLowerCase(Locale.ROOT));
            if (r == null) {
                plugin.err(p, "Unknown region. Try: <white>" + String.join(", ", regions.keySet()));
                return true;
            }
            start(p, r);
            return true;
        }
        if (plugin.getConfig().getBoolean("rtp.gui", true) && regions.size() > 1) {
            openGui(p);
        } else {
            Region r = regions.get(plugin.getConfig().getString("rtp.default-region", "overworld").toLowerCase(Locale.ROOT));
            if (r == null && !regions.isEmpty()) r = regions.values().iterator().next();
            if (r == null) {
                plugin.err(p, "RTP is not configured.");
                return true;
            }
            start(p, r);
        }
        return true;
    }

    // ================================================================ logic

    private void start(Player p, Region r) {
        UUID id = p.getUniqueId();
        if (searching.contains(id) || plugin.teleports().isWarming(p)) {
            plugin.err(p, "You are already teleporting.");
            return;
        }
        if (plugin.teleports().onCooldown(p, "rtp")) return;
        World w = Bukkit.getWorld(r.world());
        if (w == null) {
            plugin.err(p, "That dimension is not available.");
            return;
        }
        searching.add(id);
        p.closeInventory();
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
        p.sendActionBar(Text.mm("<yellow>Searching for a safe location..."));

        CompletableFuture<Location> future = new CompletableFuture<>();
        int attempts = Math.max(1, plugin.getConfig().getInt("rtp.max-attempts", 25));
        search(w, r, 0, attempts, future);

        future.thenAccept(loc -> Bukkit.getScheduler().runTask(plugin, () -> {
            searching.remove(id);
            if (!p.isOnline()) return;
            if (loc == null) {
                plugin.err(p, "Couldn't find a safe spot - please try again.");
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
                return;
            }
            plugin.teleports().warmup(p, "Random Teleport", () -> {
                loc.setYaw(p.getLocation().getYaw());
                plugin.teleports().setCooldown(p, "rtp", plugin.getConfig().getInt("rtp.cooldown", 10));
                plugin.teleports().teleport(p, loc, "Teleported to <white>X: " + loc.getBlockX()
                        + " Y: " + loc.getBlockY() + " Z: " + loc.getBlockZ() + "<green>. Good luck!");
            });
        }));
    }

    private void search(World w, Region r, int attempt, int maxAttempts, CompletableFuture<Location> out) {
        if (attempt >= maxAttempts || !plugin.isEnabled()) {
            out.complete(null);
            return;
        }
        WorldBorder wb = w.getWorldBorder();
        Location c = wb.getCenter();
        double max = Math.min(r.max(), wb.getSize() / 2.0 - 32);
        if (max <= 8) {
            out.complete(null);
            return;
        }
        double min = Math.max(0, Math.min(r.min(), max - 1));
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double angle = rnd.nextDouble(Math.PI * 2);
        double dist = Math.sqrt(rnd.nextDouble() * (max * max - min * min) + min * min);
        int x = (int) Math.floor(c.getX() + Math.cos(angle) * dist);
        int z = (int) Math.floor(c.getZ() + Math.sin(angle) * dist);

        w.getChunkAtAsync(x >> 4, z >> 4, true).whenComplete((chunk, ex) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (ex != null || chunk == null) {
                        search(w, r, attempt + 1, maxAttempts, out);
                        return;
                    }
                    Location safe = findSafe(w, x, z);
                    if (safe != null) out.complete(safe);
                    else search(w, r, attempt + 1, maxAttempts, out);
                }));
    }

    private Location findSafe(World w, int x, int z) {
        if (w.getEnvironment() == World.Environment.NETHER) {
            for (int y = 120; y > 33; y--) {
                if (isSafe(w, x, y, z)) return new Location(w, x + 0.5, y, z + 0.5);
            }
            return null;
        }
        int top = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (top <= w.getMinHeight() || top + 2 >= w.getMaxHeight()) return null;
        int y = top + 1;
        return isSafe(w, x, y, z) ? new Location(w, x + 0.5, y, z + 0.5) : null;
    }

    /** y is the feet level. */
    private boolean isSafe(World w, int x, int y, int z) {
        Block ground = w.getBlockAt(x, y - 1, z);
        Block feet = w.getBlockAt(x, y, z);
        Block head = w.getBlockAt(x, y + 1, z);
        Material g = ground.getType();
        if (!g.isSolid() || UNSAFE.contains(g) || Tag.LEAVES.isTagged(g)) return false;
        if (!feet.isPassable() || !head.isPassable() || feet.isLiquid() || head.isLiquid()) return false;
        if (UNSAFE.contains(feet.getType()) || UNSAFE.contains(head.getType())) return false;
        // no lava / fire / magma right next to the landing spot
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Material m = w.getBlockAt(x + dx, y + dy, z + dz).getType();
                    if (m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE || m == Material.MAGMA_BLOCK) return false;
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String id : regions.keySet()) if (id.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(id);
        }
        return out;
    }
}
