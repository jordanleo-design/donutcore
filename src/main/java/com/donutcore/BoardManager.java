package com.donutcore;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Per-player sidebar with money / kills / deaths / playtime / ping. */
public final class BoardManager implements CommandExecutor {

    private static final class Board {
        final Scoreboard scoreboard;
        final List<Team> teams = new ArrayList<>();

        Board(Scoreboard scoreboard) {
            this.scoreboard = scoreboard;
        }
    }

    private final DonutCore plugin;
    private final Map<UUID, Board> boards = new HashMap<>();
    private BukkitTask task;
    private List<String> lines = new ArrayList<>();
    private String title = "";
    private boolean enabled;

    public BoardManager(DonutCore plugin) {
        this.plugin = plugin;
    }

    private void readConfig() {
        enabled = plugin.getConfig().getBoolean("scoreboard.enabled", true);
        title = plugin.getConfig().getString("scoreboard.title", "<gold>Donut");
        lines = new ArrayList<>(plugin.getConfig().getStringList("scoreboard.lines"));
        if (lines.size() > 15) lines = new ArrayList<>(lines.subList(0, 15));
    }

    public void start() {
        readConfig();
        if (task != null) task.cancel();
        long ticks = Math.max(5, plugin.getConfig().getLong("scoreboard.update-ticks", 20));
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Board b = boards.get(p.getUniqueId());
                if (b != null) update(p, b);
            }
        }, ticks, ticks);
        for (Player p : Bukkit.getOnlinePlayers()) show(p);
    }

    public void reload() {
        for (Player p : Bukkit.getOnlinePlayers()) hide(p);
        start();
    }

    public void stop() {
        if (task != null) task.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) hide(p);
    }

    private static String entry(int i) {
        return "\u00A7" + Integer.toHexString(i) + "\u00A7r";
    }

    public void show(Player p) {
        if (!enabled || lines.isEmpty()) return;
        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d != null && !d.scoreboard) return;
        hide(p);

        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("donutcore", Criteria.DUMMY, Text.mm(title));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.numberFormat(NumberFormat.blank());

        Board b = new Board(sb);
        for (int i = 0; i < lines.size(); i++) {
            String e = entry(i);
            Team t = sb.registerNewTeam("l" + i);
            t.addEntry(e);
            obj.getScore(e).setScore(lines.size() - i);
            b.teams.add(t);
        }
        boards.put(p.getUniqueId(), b);
        update(p, b);
        p.setScoreboard(sb);
    }

    public void hide(Player p) {
        if (boards.remove(p.getUniqueId()) != null) {
            p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    public void forget(Player p) {
        boards.remove(p.getUniqueId());
    }

    private void update(Player p, Board b) {
        PlayerData d = plugin.data().getOrCreate(p);
        long seconds = p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L;
        double kdr = d.deaths == 0 ? d.kills : Math.round((d.kills / (double) d.deaths) * 100.0) / 100.0;
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i)
                    .replace("%player%", p.getName())
                    .replace("%money%", Text.money(d.balance))
                    .replace("%kills%", String.valueOf(d.kills))
                    .replace("%deaths%", String.valueOf(d.deaths))
                    .replace("%kdr%", String.valueOf(kdr))
                    .replace("%playtime%", Text.duration(seconds))
                    .replace("%ping%", String.valueOf(p.getPing()))
                    .replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()));
            b.teams.get(i).prefix(Text.mm(s));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!plugin.requirePlayer(sender)) return true;
        Player p = (Player) sender;
        PlayerData d = plugin.data().getOrCreate(p);
        d.scoreboard = !d.scoreboard;
        plugin.data().markDirty();
        if (d.scoreboard) {
            show(p);
            plugin.ok(p, "Scoreboard <white>enabled<green>.");
        } else {
            hide(p);
            plugin.info(p, "Scoreboard <red>disabled<gray>.");
        }
        return true;
    }
}
