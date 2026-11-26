package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class CoreListener implements Listener {

    private final DonutCore plugin;

    public CoreListener(DonutCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        boolean first = plugin.data().get(p.getUniqueId()) == null;
        plugin.data().getOrCreate(p);
        if (first) {
            plugin.info(p, "Welcome to the server! You start with <green>"
                    + Text.money(plugin.economy().get(p.getUniqueId()))
                    + "<gray>. Use <yellow>/shop<gray>, <yellow>/rtp<gray> and <yellow>/sell<gray> to get going.");
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) plugin.board().show(p);
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.board().forget(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        plugin.data().getOrCreate(victim).deaths++;
        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim)) {
            plugin.data().getOrCreate(killer).kills++;
        }
        plugin.data().markDirty();
    }
}
