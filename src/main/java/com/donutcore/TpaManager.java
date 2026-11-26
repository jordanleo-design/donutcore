package com.donutcore;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /tpa /tpahere /tpaccept /tpdeny /tpcancel /tpatoggle */
public final class TpaManager implements Listener, CommandExecutor, TabCompleter {

    private enum Type { TO, HERE }

    private record Request(UUID from, UUID to, Type type, long expires) {}

    private final DonutCore plugin;
    /** target -> (sender -> request) */
    private final Map<UUID, Map<UUID, Request>> incoming = new HashMap<>();

    public TpaManager(DonutCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "tpa" -> send(p, args, Type.TO);
            case "tpahere" -> send(p, args, Type.HERE);
            case "tpaccept" -> accept(p, args);
            case "tpdeny" -> deny(p, args);
            case "tpcancel" -> cancel(p);
            case "tpatoggle" -> toggle(p);
            default -> { }
        }
        return true;
    }

    // ---------------------------------------------------------------- send

    private void send(Player p, String[] args, Type type) {
        if (args.length < 1) {
            plugin.err(p, "Usage: /" + (type == Type.TO ? "tpa" : "tpahere") + " <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            plugin.err(p, "That player is not online.");
            return;
        }
        if (target.equals(p)) {
            plugin.err(p, "You can't teleport to yourself.");
            return;
        }
        PlayerData td = plugin.data().get(target.getUniqueId());
        if (td != null && !td.tpaEnabled) {
            plugin.err(p, "<white>" + target.getName() + " <red>is not accepting teleport requests.");
            return;
        }
        int expire = Math.max(5, plugin.getConfig().getInt("tpa.expire-seconds", 60));
        Request req = new Request(p.getUniqueId(), target.getUniqueId(), type, System.currentTimeMillis() + expire * 1000L);
        incoming.computeIfAbsent(target.getUniqueId(), k -> new HashMap<>()).put(p.getUniqueId(), req);

        plugin.ok(p, "Request sent to <white>" + target.getName() + "<green>. It expires in <white>" + expire + "s<green>. "
                + "<gray>(<click:run_command:'/tpcancel'><hover:show_text:'<red>Cancel your requests'><red>[cancel]</red></hover></click><gray>)");

        String what = type == Type.TO ? "wants to teleport <white>to you" : "wants you to teleport <white>to them";
        Component line = Text.mm("<gold><bold>TPA</bold> <dark_gray>» <white>" + p.getName() + " <gray>" + what + "<gray>. "
                + "<click:run_command:'/tpaccept " + p.getName() + "'><hover:show_text:'<green>Click to accept'><green><bold>[ACCEPT]</bold></green></hover></click> "
                + "<click:run_command:'/tpdeny " + p.getName() + "'><hover:show_text:'<red>Click to deny'><red><bold>[DENY]</bold></red></hover></click>");
        target.sendMessage(line);
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.4f);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Map<UUID, Request> map = incoming.get(req.to());
            if (map != null && map.get(req.from()) == req) {
                map.remove(req.from());
                Player f = Bukkit.getPlayer(req.from());
                if (f != null) plugin.info(f, "Your teleport request to <white>" + target.getName() + "<gray> expired.");
            }
        }, expire * 20L);
    }

    // ---------------------------------------------------------------- accept / deny

    private Request pick(Player target, String[] args) {
        Map<UUID, Request> map = incoming.get(target.getUniqueId());
        if (map == null || map.isEmpty()) return null;
        long now = System.currentTimeMillis();
        map.values().removeIf(r -> r.expires() < now);
        if (map.isEmpty()) return null;
        if (args.length > 0) {
            Player sender = Bukkit.getPlayerExact(args[0]);
            return sender == null ? null : map.get(sender.getUniqueId());
        }
        Request best = null;
        for (Request r : map.values()) if (best == null || r.expires() > best.expires()) best = r;
        return best;
    }

    private void accept(Player target, String[] args) {
        Request req = pick(target, args);
        if (req == null) {
            plugin.err(target, "You have no pending teleport request" + (args.length > 0 ? " from that player." : "."));
            return;
        }
        incoming.get(target.getUniqueId()).remove(req.from());
        Player from = Bukkit.getPlayer(req.from());
        if (from == null) {
            plugin.err(target, "That player is no longer online.");
            return;
        }
        Player mover = req.type() == Type.TO ? from : target;
        Player dest = req.type() == Type.TO ? target : from;
        if (plugin.teleports().isWarming(mover)) {
            plugin.err(target, "<white>" + mover.getName() + " <red>is already teleporting.");
            return;
        }
        plugin.ok(target, "Accepted <white>" + from.getName() + "<green>'s request.");
        plugin.ok(from, "<white>" + target.getName() + " <green>accepted your request!");
        plugin.teleports().warmup(mover, "Teleporting", () -> {
            if (!dest.isOnline()) {
                plugin.err(mover, "<white>" + dest.getName() + " <red>went offline.");
                return;
            }
            plugin.teleports().teleport(mover, dest.getLocation(), "Teleported to <white>" + dest.getName() + "<green>.");
        });
    }

    private void deny(Player target, String[] args) {
        Request req = pick(target, args);
        if (req == null) {
            plugin.err(target, "You have no pending teleport request" + (args.length > 0 ? " from that player." : "."));
            return;
        }
        incoming.get(target.getUniqueId()).remove(req.from());
        Player from = Bukkit.getPlayer(req.from());
        plugin.info(target, "Request denied.");
        if (from != null) plugin.err(from, "<white>" + target.getName() + " <red>denied your teleport request.");
    }

    private void cancel(Player p) {
        int removed = 0;
        for (Map<UUID, Request> map : incoming.values()) {
            if (map.remove(p.getUniqueId()) != null) removed++;
        }
        if (removed == 0) plugin.err(p, "You have no outgoing requests.");
        else plugin.ok(p, "Cancelled " + removed + " outgoing request" + (removed == 1 ? "" : "s") + ".");
    }

    private void toggle(Player p) {
        PlayerData d = plugin.data().getOrCreate(p);
        d.tpaEnabled = !d.tpaEnabled;
        plugin.data().markDirty();
        if (d.tpaEnabled) plugin.ok(p, "Teleport requests are now <white>enabled<green>.");
        else plugin.info(p, "Teleport requests are now <red>disabled<gray>.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        incoming.remove(id);
        for (Map<UUID, Request> map : incoming.values()) map.remove(id);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (args.length == 1 && (name.equals("tpa") || name.equals("tpahere") || name.equals("tpaccept") || name.equals("tpdeny"))) {
            String pre = args[0].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (sender instanceof Player s && s.equals(p)) continue;
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pre)) out.add(p.getName());
            }
        }
        return out;
    }
}
