package com.donutcore;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class PlayerData {
    public final UUID id;
    public String name;
    public double balance;
    public int kills;
    public int deaths;
    public boolean scoreboard = true;
    public boolean tpaEnabled = true;
    public final Map<String, Home> homes = new LinkedHashMap<>();

    public PlayerData(UUID id, String name) {
        this.id = id;
        this.name = name;
    }
}
