package com.donutcore;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.potion.PotionType;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Formatting + parsing helpers. */
public final class Text {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final DecimalFormatSymbols SYM = DecimalFormatSymbols.getInstance(Locale.US);

    private Text() {}

    public static Component mm(String s) {
        return MM.deserialize(s);
    }

    /** MiniMessage for item names / lore: not italic unless asked. */
    public static Component item(String s) {
        return MM.deserialize(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String money(double v) {
        return "$" + compact(v);
    }

    public static String full(double v) {
        return "$" + new DecimalFormat("#,##0.##", SYM).format(v);
    }

    public static String compact(double v) {
        double a = Math.abs(v);
        DecimalFormat f = new DecimalFormat("0.##", SYM);
        if (a >= 1e12) return f.format(v / 1e12) + "T";
        if (a >= 1e9) return f.format(v / 1e9) + "B";
        if (a >= 1e6) return f.format(v / 1e6) + "M";
        if (a >= 1e3) return f.format(v / 1e3) + "K";
        return f.format(v);
    }

    /** Parses 1500, 1.5k, 2m, 3b, 1t, $1,000. Returns -1 when invalid. */
    public static double parseAmount(String in) {
        if (in == null) return -1;
        String s = in.trim().toLowerCase(Locale.ROOT).replace("$", "").replace(",", "");
        if (s.isEmpty()) return -1;
        double mult = 1;
        char last = s.charAt(s.length() - 1);
        switch (last) {
            case 'k' -> mult = 1e3;
            case 'm' -> mult = 1e6;
            case 'b' -> mult = 1e9;
            case 't' -> mult = 1e12;
            default -> { }
        }
        if (mult != 1) s = s.substring(0, s.length() - 1);
        if (!s.matches("\\d+(\\.\\d+)?|\\.\\d+")) return -1;
        try {
            double d = Double.parseDouble(s) * mult;
            if (Double.isNaN(d) || Double.isInfinite(d) || d < 0) return -1;
            return d;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    public static String pretty(Material m) {
        String[] parts = m.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    public static String duration(long seconds) {
        if (seconds < 0) seconds = 0;
        long d = seconds / 86400, h = (seconds % 86400) / 3600, m = (seconds % 3600) / 60;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m";
        return seconds + "s";
    }

    public static Enchantment enchantment(String name) {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)
                .get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)));
    }

    public static PotionType potionType(String name) {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.POTION)
                .get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)));
    }
}
