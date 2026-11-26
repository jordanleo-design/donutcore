package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /sethome /home /delhome /homes /spawn /setspawn */
public final class HomeCommands implements CommandExecutor, TabCompleter {

    private final DonutCore plugin;

    public HomeCommands(DonutCore plugin) {
        this.plugin = plugin;
    }

    private int maxHomes(Player p) {
        int cap = plugin.getConfig().getInt("homes.max-cap", 50);
        int base = plugin.getConfig().getInt("homes.default", 3);
        for (int i = cap; i > base; i--) {
            if (p.hasPermission("donutcore.homes." + i)) return i;
        }
        return base;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        PlayerData d = plugin.data().getOrCreate(p);
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "sethome" -> {
                String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "home";
                if (!name.matches("[a-z0-9_-]{1,16}")) {
                    plugin.err(p, "Home names can be 1-16 letters, numbers, - or _.");
                    return true;
                }
                if (!d.homes.containsKey(name) && d.homes.size() >= maxHomes(p)) {
                    plugin.err(p, "You've reached your home limit (<white>" + maxHomes(p) + "<red>). Use /delhome to free a slot.");
                    return true;
                }
                d.homes.put(name, Home.of(p.getLocation()));
                plugin.data().markDirty();
                plugin.ok(p, "Home <white>" + name + "<green> set! <gray>(" + d.homes.size() + "/" + maxHomes(p) + ")");
            }
            case "delhome" -> {
                if (args.length < 1) {
                    plugin.err(p, "Usage: /delhome <name>");
                    return true;
                }
                if (d.homes.remove(args[0].toLowerCase(Locale.ROOT)) == null) {
                    plugin.err(p, "You don't have a home called <white>" + args[0] + "<red>.");
                    return true;
                }
                plugin.data().markDirty();
                plugin.ok(p, "Home deleted.");
            }
            case "homes" -> {
                if (d.homes.isEmpty()) {
                    plugin.info(p, "You have no homes. Use <yellow>/sethome <name><gray>.");
                    return true;
                }
                plugin.info(p, "Homes (" + d.homes.size() + "/" + maxHomes(p) + "): <white>" + String.join("<gray>, <white>", d.homes.keySet()));
            }
            case "home" -> {
                if (d.homes.isEmpty()) {
                    plugin.err(p, "You have no homes. Use /sethome first.");
                    return true;
                }
                String name;
                if (args.length > 0) {
                    name = args[0].toLowerCase(Locale.ROOT);
                } else if (d.homes.size() == 1) {
                    name = d.homes.keySet().iterator().next();
                } else if (d.homes.containsKey("home")) {
                    name = "home";
                } else {
                    plugin.info(p, "Pick a home: <white>" + String.join("<gray>, <white>", d.homes.keySet()));
                    return true;
                }
                Home h = d.homes.get(name);
                if (h == null) {
                    plugin.err(p, "You don't have a home called <white>" + name + "<red>.");
                    return true;
                }
                Location loc = h.toLocation();
                if (loc == null) {
                    plugin.err(p, "That home's world is not loaded.");
                    return true;
                }
                if (plugin.teleports().isWarming(p)) return true;
                final String homeName = name;
                plugin.teleports().warmup(p, "Home", () ->
                        plugin.teleports().teleport(p, loc, "Teleported to home <white>" + homeName + "<green>."));
            }
            case "spawn" -> {
                if (plugin.teleports().isWarming(p)) return true;
                plugin.teleports().warmup(p, "Spawn", () ->
                        plugin.teleports().teleport(p, spawnLocation(), "Welcome back to spawn!"));
            }
            case "setspawn" -> {
                if (!p.hasPermission("donutcore.admin")) {
                    plugin.err(p, "No permission.");
                    return true;
                }
                plugin.data().setSpawn(p.getLocation());
                plugin.ok(p, "Spawn set to your location.");
            }
            default -> { }
        }
        return true;
    }

    private Location spawnLocation() {
        Location l = plugin.data().spawn();
        if (l != null) return l;
        return Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (args.length == 1 && (name.equals("home") || name.equals("delhome")) && sender instanceof Player p) {
            PlayerData d = plugin.data().get(p.getUniqueId());
            if (d != null) for (String h : d.homes.keySet()) if (h.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(h);
        }
        return out;
    }
}
