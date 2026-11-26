package com.donutcore;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class DonutCore extends JavaPlugin {

    private ExecutorService io;
    private String prefix;

    private DataManager data;
    private Economy economy;
    private TeleportService teleports;
    private ShopManager shop;
    private SellManager sell;
    private RtpManager rtp;
    private TpaManager tpa;
    private HomeCommands homes;
    private AuctionManager auctions;
    private BoardManager board;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        prefix = getConfig().getString("prefix", "<gold>Donut <dark_gray>» ");

        io = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "DonutCore-IO");
            t.setDaemon(true);
            return t;
        });

        data = new DataManager(this);
        data.load();
        economy = new Economy(this);
        teleports = new TeleportService(this);
        shop = new ShopManager(this);
        shop.load();
        sell = new SellManager(this);
        rtp = new RtpManager(this);
        rtp.reload();
        tpa = new TpaManager(this);
        homes = new HomeCommands(this);
        auctions = new AuctionManager(this);
        auctions.load();
        board = new BoardManager(this);
        EconomyCommands eco = new EconomyCommands(this);

        var pm = Bukkit.getPluginManager();
        pm.registerEvents(teleports, this);
        pm.registerEvents(shop, this);
        pm.registerEvents(sell, this);
        pm.registerEvents(rtp, this);
        pm.registerEvents(tpa, this);
        pm.registerEvents(auctions, this);
        pm.registerEvents(new CoreListener(this), this);

        cmd("shop", shop);
        cmd("sell", sell);
        cmd("worth", sell);
        cmd("rtp", rtp);
        cmd("tpa", tpa);
        cmd("tpahere", tpa);
        cmd("tpaccept", tpa);
        cmd("tpdeny", tpa);
        cmd("tpcancel", tpa);
        cmd("tpatoggle", tpa);
        cmd("sethome", homes);
        cmd("home", homes);
        cmd("delhome", homes);
        cmd("homes", homes);
        cmd("spawn", homes);
        cmd("setspawn", homes);
        cmd("ah", auctions);
        cmd("bal", eco);
        cmd("pay", eco);
        cmd("baltop", eco);
        cmd("eco", eco);
        cmd("scoreboard", board);
        cmd("donutcore", (sender, command, label, args) -> {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                prefix = getConfig().getString("prefix", prefix);
                shop.load();
                rtp.reload();
                board.reload();
                ok(sender, "Configuration and shop reloaded.");
            } else {
                info(sender, "DonutCore v" + getPluginMeta().getVersion() + " <dark_gray>- <gray>/donutcore reload");
            }
            return true;
        });

        board.start();

        long period = Math.max(5, getConfig().getLong("autosave-seconds", 30)) * 20L;
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (data.isDirty()) data.saveAsync();
        }, period, period);

        getLogger().info("DonutCore enabled.");
    }

    @Override
    public void onDisable() {
        if (board != null) board.stop();
        if (io != null) {
            io.shutdown();
            try {
                io.awaitTermination(10, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        if (data != null) data.saveSync();
        if (auctions != null) auctions.saveSync();
    }

    private void cmd(String name, CommandExecutor executor) {
        PluginCommand c = getCommand(name);
        if (c == null) {
            getLogger().warning("Command '" + name + "' missing from plugin.yml");
            return;
        }
        c.setExecutor(executor);
        if (executor instanceof TabCompleter tc) c.setTabCompleter(tc);
    }

    // ---------------------------------------------------------------- messaging

    public void info(CommandSender s, String msg) {
        s.sendMessage(Text.mm(prefix + "<gray>" + msg));
    }

    public void ok(CommandSender s, String msg) {
        s.sendMessage(Text.mm(prefix + "<green>" + msg));
    }

    public void err(CommandSender s, String msg) {
        s.sendMessage(Text.mm(prefix + "<red>" + msg));
    }

    public boolean requirePlayer(CommandSender s) {
        if (s instanceof Player) return true;
        err(s, "Only players can use this command.");
        return false;
    }

    // ---------------------------------------------------------------- accessors

    public ExecutorService io() { return io; }
    public DataManager data() { return data; }
    public Economy economy() { return economy; }
    public TeleportService teleports() { return teleports; }
    public ShopManager shop() { return shop; }
    public SellManager sell() { return sell; }
    public RtpManager rtp() { return rtp; }
    public AuctionManager auctions() { return auctions; }
    public BoardManager board() { return board; }
}
