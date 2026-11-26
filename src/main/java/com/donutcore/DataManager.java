package com.donutcore;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/** Stores balances, stats and homes in plugins/DonutCore/data.yml. */
public final class DataManager {

    private final DonutCore plugin;
    private final File file;
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private Home spawn;
    private boolean dirty;

    public DataManager(DonutCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sp = y.getConfigurationSection("spawn");
        if (sp != null) spawn = readHome(sp);
        ConfigurationSection sec = y.getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            PlayerData d = new PlayerData(id, s.getString("name", "Unknown"));
            d.balance = s.getDouble("balance");
            d.kills = s.getInt("kills");
            d.deaths = s.getInt("deaths");
            d.scoreboard = s.getBoolean("scoreboard", true);
            d.tpaEnabled = s.getBoolean("tpa", true);
            ConfigurationSection h = s.getConfigurationSection("homes");
            if (h != null) {
                for (String n : h.getKeys(false)) {
                    ConfigurationSection hs = h.getConfigurationSection(n);
                    if (hs != null) d.homes.put(n, readHome(hs));
                }
            }
            players.put(id, d);
        }
        plugin.getLogger().info("Loaded data for " + players.size() + " players.");
    }

    private Home readHome(ConfigurationSection s) {
        return new Home(s.getString("world", "world"), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    private void writeHome(YamlConfiguration y, String path, Home h) {
        y.set(path + ".world", h.world());
        y.set(path + ".x", h.x());
        y.set(path + ".y", h.y());
        y.set(path + ".z", h.z());
        y.set(path + ".yaw", (double) h.yaw());
        y.set(path + ".pitch", (double) h.pitch());
    }

    private String serialize() {
        YamlConfiguration y = new YamlConfiguration();
        if (spawn != null) writeHome(y, "spawn", spawn);
        for (PlayerData d : players.values()) {
            String p = "players." + d.id;
            y.set(p + ".name", d.name);
            y.set(p + ".balance", d.balance);
            y.set(p + ".kills", d.kills);
            y.set(p + ".deaths", d.deaths);
            y.set(p + ".scoreboard", d.scoreboard);
            y.set(p + ".tpa", d.tpaEnabled);
            for (Map.Entry<String, Home> e : d.homes.entrySet()) {
                writeHome(y, p + ".homes." + e.getKey(), e.getValue());
            }
        }
        return y.saveToString();
    }

    public void saveAsync() {
        dirty = false;
        String data = serialize();
        plugin.io().execute(() -> writeAtomic(plugin, file, data));
    }

    public void saveSync() {
        dirty = false;
        writeAtomic(plugin, file, serialize());
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markDirty() {
        dirty = true;
    }

    public static void writeAtomic(DonutCore plugin, File target, String data) {
        try {
            Files.createDirectories(target.toPath().getParent());
            Path tmp = target.toPath().resolveSibling(target.getName() + ".tmp");
            Files.writeString(tmp, data, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFail) {
                Files.move(tmp, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save " + target.getName(), ex);
        }
    }

    // ---------------------------------------------------------------- access

    public PlayerData get(UUID id) {
        return players.get(id);
    }

    public PlayerData getOrCreate(UUID id, String name) {
        PlayerData d = players.get(id);
        if (d == null) {
            d = new PlayerData(id, name);
            d.balance = plugin.getConfig().getDouble("economy.starting-balance", 500);
            players.put(id, d);
            dirty = true;
        }
        return d;
    }

    public PlayerData getOrCreate(Player p) {
        PlayerData d = getOrCreate(p.getUniqueId(), p.getName());
        if (!d.name.equals(p.getName())) {
            d.name = p.getName();
            dirty = true;
        }
        return d;
    }

    public PlayerData byName(String name) {
        for (PlayerData d : players.values()) {
            if (d.name.equalsIgnoreCase(name)) return d;
        }
        return null;
    }

    public Collection<PlayerData> all() {
        return players.values();
    }

    public Location spawn() {
        return spawn == null ? null : spawn.toLocation();
    }

    public void setSpawn(Location l) {
        spawn = Home.of(l);
        dirty = true;
    }
}
