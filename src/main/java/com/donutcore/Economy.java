package com.donutcore;

import java.util.UUID;

public final class Economy {

    private final DonutCore plugin;

    public Economy(DonutCore plugin) {
        this.plugin = plugin;
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public double get(UUID id) {
        PlayerData d = plugin.data().get(id);
        return d == null ? 0 : d.balance;
    }

    public boolean has(UUID id, double amount) {
        return get(id) + 0.0001 >= amount;
    }

    public void set(UUID id, double amount) {
        PlayerData d = plugin.data().getOrCreate(id, "Unknown");
        d.balance = Math.max(0, round(amount));
        plugin.data().markDirty();
    }

    public void add(UUID id, double amount) {
        set(id, get(id) + amount);
    }

    public boolean take(UUID id, double amount) {
        if (!has(id, amount)) return false;
        set(id, get(id) - amount);
        return true;
    }
}
