package com.donutcore;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Shared warm-up, cooldown and effects for every teleport type. */
public final class TeleportService implements Listener {

    private final DonutCore plugin;
    private final Map<UUID, BukkitTask> warmups = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();

    public TeleportService(DonutCore plugin) {
        this.plugin = plugin;
    }

    public boolean isWarming(Player p) {
        return warmups.containsKey(p.getUniqueId());
    }

    // ---------------------------------------------------------------- cooldowns

    /** @return true (and tells the player) when still on cooldown. */
    public boolean onCooldown(Player p, String type) {
        if (p.hasPermission("donutcore.bypass.cooldown")) return false;
        String key = p.getUniqueId() + ":" + type;
        Long exp = cooldowns.get(key);
        if (exp == null) return false;
        long left = (exp - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            cooldowns.remove(key);
            return false;
        }
        plugin.err(p, "You must wait <yellow>" + left + "s <red>before using this again.");
        return true;
    }

    public void setCooldown(Player p, String type, int seconds) {
        if (seconds <= 0) return;
        cooldowns.put(p.getUniqueId() + ":" + type, System.currentTimeMillis() + seconds * 1000L);
    }

    // ---------------------------------------------------------------- warm-up

    public void warmup(Player player, String label, Runnable onFinish) {
        int seconds = player.hasPermission("donutcore.bypass.warmup") ? 0 : plugin.getConfig().getInt("teleport.warmup", 3);
        cancelWarmup(player, null);
        if (seconds <= 0) {
            onFinish.run();
            return;
        }
        UUID id = player.getUniqueId();
        int[] left = {seconds};
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    warmups.remove(id);
                    cancel();
                    return;
                }
                if (left[0] <= 0) {
                    warmups.remove(id);
                    cancel();
                    player.clearTitle();
                    onFinish.run();
                    return;
                }
                player.showTitle(Title.title(
                        Text.mm("<gradient:#ffb347:#ffcc33><bold>" + label + "</bold></gradient>"),
                        Text.mm("<gray>in <yellow>" + left[0] + "s <dark_gray>• <gray>stand still!"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(200))));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.0f + (seconds - left[0]) * 0.15f);
                left[0]--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
        warmups.put(id, task);
    }

    /** Cancels a warm-up. When reason is non-null the player is told. */
    public void cancelWarmup(Player p, String reason) {
        BukkitTask t = warmups.remove(p.getUniqueId());
        if (t == null) return;
        t.cancel();
        p.clearTitle();
        if (reason != null) {
            plugin.err(p, reason);
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
        }
    }

    // ---------------------------------------------------------------- teleporting

    public void teleport(Player p, Location to, String doneMessage) {
        Location from = p.getLocation();
        from.getWorld().spawnParticle(Particle.PORTAL, from.clone().add(0, 1, 0), 50, 0.3, 0.6, 0.3, 0.3);
        p.teleportAsync(to, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) return;
                    if (success) {
                        Location now = p.getLocation();
                        now.getWorld().spawnParticle(Particle.PORTAL, now.clone().add(0, 1, 0), 50, 0.3, 0.6, 0.3, 0.3);
                        p.playSound(now, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
                        if (doneMessage != null) plugin.ok(p, doneMessage);
                    } else {
                        plugin.err(p, "The teleport failed.");
                    }
                }));
    }

    // ---------------------------------------------------------------- events

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (warmups.isEmpty() || !warmups.containsKey(e.getPlayer().getUniqueId())) return;
        if (!plugin.getConfig().getBoolean("teleport.cancel-on-move", true)) return;
        Location a = e.getFrom();
        Location b = e.getTo();
        if (b == null) return;
        if (a.getBlockX() != b.getBlockX() || a.getBlockZ() != b.getBlockZ()) {
            cancelWarmup(e.getPlayer(), "You moved - teleport cancelled.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!warmups.containsKey(p.getUniqueId())) return;
        if (!plugin.getConfig().getBoolean("teleport.cancel-on-damage", true)) return;
        cancelWarmup(p, "You took damage - teleport cancelled.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cancelWarmup(e.getPlayer(), null);
    }
}
