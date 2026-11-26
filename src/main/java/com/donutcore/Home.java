package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** A saved location that does not need the world to be loaded to exist. */
public record Home(String world, double x, double y, double z, float yaw, float pitch) {

    public static Home of(Location l) {
        return new Home(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }

    /** @return the location, or null if the world is not loaded. */
    public Location toLocation() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, x, y, z, yaw, pitch);
    }
}
