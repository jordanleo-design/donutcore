package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** /bal /pay /baltop /eco */
public final class EconomyCommands implements CommandExecutor, TabCompleter {

    private final DonutCore plugin;

    public EconomyCommands(DonutCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "bal" -> balance(sender, args);
            case "pay" -> pay(sender, args);
            case "baltop" -> baltop(sender);
            case "eco" -> eco(sender, args);
            default -> { }
        }
        return true;
    }

    private void balance(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (!plugin.requirePlayer(sender)) return;
            double b = plugin.economy().get(((Player) sender).getUniqueId());
            plugin.info(sender, "Your balance: <green>" + Text.money(b) + " <dark_gray>(" + Text.full(b) + ")");
            return;
        }
        PlayerData d = plugin.data().byName(args[0]);
        if (d == null) {
            plugin.err(sender, "Unknown player <white>" + args[0]);
            return;
        }
        plugin.info(sender, "<white>" + d.name + "<gray>'s balance: <green>" + Text.money(d.balance));
    }

    private void pay(CommandSender sender, String[] args) {
        if (!plugin.requirePlayer(sender)) return;
        Player p = (Player) sender;
        if (args.length < 2) {
            plugin.err(p, "Usage: /pay <player> <amount>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            plugin.err(p, "That player is not online.");
            return;
        }
        if (target.equals(p)) {
            plugin.err(p, "You can't pay yourself.");
            return;
        }
        double amount = Text.parseAmount(args[1]);
        if (amount < 0.01) {
            plugin.err(p, "Enter a valid amount, e.g. <white>1500<red>, <white>1.5k<red> or <white>2m<red>.");
            return;
        }
        if (!plugin.economy().take(p.getUniqueId(), amount)) {
            plugin.err(p, "You don't have enough money. Balance: <white>" + Text.money(plugin.economy().get(p.getUniqueId())));
            return;
        }
        plugin.economy().add(target.getUniqueId(), amount);
        plugin.ok(p, "You paid <white>" + target.getName() + " <green>" + Text.money(amount) + "<green>.");
        plugin.ok(target, "<white>" + p.getName() + " <green>sent you <gold>" + Text.money(amount) + "<green>.");
    }

    private void baltop(CommandSender sender) {
        List<PlayerData> top = new ArrayList<>(plugin.data().all());
        top.sort(Comparator.comparingDouble((PlayerData d) -> d.balance).reversed());
        sender.sendMessage(Text.mm("<gradient:#ffb347:#ffcc33><bold>Richest Players</bold></gradient>"));
        int rank = 1;
        for (PlayerData d : top) {
            if (rank > 10) break;
            String color = switch (rank) {
                case 1 -> "<gold>";
                case 2 -> "<gray>";
                case 3 -> "<#cd7f32>";
                default -> "<dark_gray>";
            };
            sender.sendMessage(Text.mm(color + "#" + rank + " <white>" + d.name + " <dark_gray>» <green>" + Text.money(d.balance)));
            rank++;
        }
        if (top.isEmpty()) plugin.info(sender, "Nobody has any money yet.");
    }

    private void eco(CommandSender sender, String[] args) {
        if (!sender.hasPermission("donutcore.admin")) {
            plugin.err(sender, "No permission.");
            return;
        }
        if (args.length < 3) {
            plugin.err(sender, "Usage: /eco <give|take|set> <player> <amount>");
            return;
        }
        PlayerData d = plugin.data().byName(args[1]);
        if (d == null) {
            plugin.err(sender, "Unknown player <white>" + args[1]);
            return;
        }
        double amount = Text.parseAmount(args[2]);
        if (amount < 0) {
            plugin.err(sender, "Invalid amount.");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "give" -> plugin.economy().add(d.id, amount);
            case "take" -> plugin.economy().set(d.id, Math.max(0, d.balance - amount));
            case "set" -> plugin.economy().set(d.id, amount);
            default -> {
                plugin.err(sender, "Usage: /eco <give|take|set> <player> <amount>");
                return;
            }
        }
        plugin.ok(sender, d.name + " now has <white>" + Text.money(d.balance) + "<green>.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (name.equals("eco") && args.length == 1) {
            for (String s : List.of("give", "take", "set")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if ((name.equals("eco") && args.length == 2) || ((name.equals("pay") || name.equals("bal")) && args.length == 1)) {
            String pre = args[args.length - 1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(pre)) out.add(p.getName());
        }
        return out;
    }
}
