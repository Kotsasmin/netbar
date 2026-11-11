package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class NetBarPlugin extends JavaPlugin implements TabExecutor, Listener {
    static final String PERM = "netbar.use";
    private static final long REFRESH_TICKS = 20; // once a second, like the stream bar

    private ToggleStore toggles;
    private SocketProbe probe;
    private final ProcessStats stats = new ProcessStats();
    private final SpeedTracker speed = new SpeedTracker();
    /** Last cumulative tcpi_sndbuf_limited per player, to tell whether the buffer limited sending this second. */
    private final Map<UUID, Long> lastSndbufLimited = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        toggles = new ToggleStore(getDataFolder(), getLogger());
        probe = new SocketProbe(getLogger());
        getLogger().info("Reading sockets with " + probe.mode());
        var cmd = getCommand("netbar");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::refresh, REFRESH_TICKS, REFRESH_TICKS);
    }

    private void refresh() {
        boolean sampled = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!toggles.isOn(p.getUniqueId()) || !p.hasPermission(PERM)) continue;
            if (!sampled) {
                stats.sample();
                sampled = true;
            }
            p.sendActionBar(barFor(p));
        }
        if (!sampled) stats.sample(); // keep the alloc baseline fresh
    }

    private Component barFor(Player p) {
        Channel ch = ChannelResolver.channelOf(p);
        TcpInfo t = probe.read(ch);
        if (t == null) {
            return Component.text("NetBar: no native TCP socket (Linux + native transport needed, see /netbar status)",
                    NamedTextColor.RED);
        }
        return BarFormatter.format(t, sndbufCapped(p.getUniqueId(), t), stats.allocMBps(), stats.cpuPct(), speed.blocksPerSecond(p));
    }

    /**
     * True when the kernel says sending was held back by the send buffer since the last refresh.
     * Without that counter (Netty fallback) it uses the same rule the stream bar appears to use:
     * the congestion window is larger than the usable half of SO_SNDBUF.
     */
    private boolean sndbufCapped(UUID id, TcpInfo t) {
        if (t.sndbufLimitedUs() >= 0) {
            Long prev = lastSndbufLimited.put(id, t.sndbufLimitedUs());
            return prev != null && t.sndbufLimitedUs() > prev;
        }
        return t.sndBuf() > 0 && t.cwndBytes() > t.sndBuf() / 2;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastSndbufLimited.remove(e.getPlayer().getUniqueId());
        speed.forget(e.getPlayer().getUniqueId());
    }

    // ---- commands ----

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(Component.text("You don't have permission to use this.", NamedTextColor.RED));
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase();
        switch (sub) {
            case "toggle" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Component.text("Only players can show the action bar.", NamedTextColor.RED));
                    return true;
                }
                boolean on = toggles.toggle(p.getUniqueId());
                lastSndbufLimited.remove(p.getUniqueId());
                p.sendMessage(Component.text("NetBar " + (on ? "on" : "off") + ".",
                        on ? NamedTextColor.GREEN : NamedTextColor.GRAY));
                if (!on) p.sendActionBar(Component.empty());
            }
            case "status" -> status(sender);
            case "help", "hint", "?" -> Help.send(sender);
            default -> sender.sendMessage(Component.text("Usage: /netbar <toggle|help|status>", NamedTextColor.RED));
        }
        return true;
    }

    private void status(CommandSender sender) {
        sender.sendMessage(Component.text("NetBar reader: " + probe.mode(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("System default congestion control: "
                + CongestionControl.label(CongestionControl.systemDefault()), NamedTextColor.GRAY));
        if (sender instanceof Player p) {
            Channel ch = ChannelResolver.channelOf(p);
            sender.sendMessage(Component.text("Your channel: " + (ch == null ? "not found"
                    : ch.getClass().getSimpleName() + " " + ch.localAddress() + " -> " + ch.remoteAddress()), NamedTextColor.GRAY));
            sender.sendMessage(Component.text("Bar: " + (toggles.isOn(p.getUniqueId()) ? "on" : "off"), NamedTextColor.GRAY));
            sender.sendMessage(Component.text("Behind a proxy, these stats describe the proxy <-> this server link, not the player's internet connection.",
                    NamedTextColor.DARK_GRAY));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(PERM)) {
            return List.of("toggle", "help", "status").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        return List.of();
    }
}
