package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class NetBarPlugin extends JavaPlugin implements TabExecutor, Listener {
    static final String PERM = "netbar.use";
    private static final List<String> SUBCOMMANDS = Arrays.asList("toggle", "mode", "watch", "trace", "status", "reload", "help");
    private static final List<String> MODES = Arrays.asList("classic", "full", "short");
    private static final long TRACE_COOLDOWN_MS = 10_000;

    private Settings settings;
    private Verdict.Limits limits;
    private SocketProbe probe;
    private ActionBar actionBar;
    private ServerStats serverStats;
    private final ProcessStats processStats = new ProcessStats();
    private final SystemStats systemStats = new SystemStats();
    /** Stats per watched connection (target player UUID). */
    private final Map<UUID, TargetStats> targets = new ConcurrentHashMap<UUID, TargetStats>();
    /** Admin UUID -> player they're watching (absent = themselves). Not saved. */
    private final Map<UUID, UUID> watching = new ConcurrentHashMap<UUID, UUID>();
    private final Map<UUID, Long> lastTrace = new ConcurrentHashMap<UUID, Long>();
    /** FULL mode sidebars, per admin. */
    private final Map<UUID, Sidebar> sidebars = new ConcurrentHashMap<UUID, Sidebar>();
    /** Our own tick counter: Bukkit#getCurrentTick doesn't exist before Paper 1.13. */
    private long tick;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        limits = Verdict.Limits.from(getConfig().getConfigurationSection("verdict"));
        settings = new Settings(getDataFolder(), getLogger());
        probe = new SocketProbe(getLogger());
        actionBar = new ActionBar(getLogger());
        actionBar.detect();
        serverStats = new ServerStats();
        PluginCommand cmd = getCommand("netbar");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, new Runnable() {
            public void run() {
                refresh();
            }
        }, 1L, 1L);
        for (String line : capabilityLines(null)) getLogger().info(line.replaceAll("§.", ""));
    }

    @Override
    public void onDisable() {
        for (Sidebar sb : sidebars.values()) sb.remove();
        sidebars.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            TargetStats ts = targets.remove(p.getUniqueId());
            if (ts != null) ts.close(p);
        }
    }

    // ---- every tick ----

    private void refresh() {
        tick++;
        serverStats.onTick(); // one System.nanoTime(): keeps TPS ready the moment someone turns the bar on
        // The heavier sampling (JVM, heap/GC, /proc) only runs while someone is looking at the bar,
        // so a server where nobody has it on pays nothing for it.
        boolean anyone = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (settings.isOn(p.getUniqueId()) && p.hasPermission(PERM)) { anyone = true; break; }
        }
        if (!anyone) {
            if (!sidebars.isEmpty()) for (Player p : Bukkit.getOnlinePlayers()) removeSidebar(p);
            return;
        }
        processStats.sample();
        systemStats.sample();
        double tps = -2, mspt = -2;
        for (Player admin : Bukkit.getOnlinePlayers()) {
            if (!settings.isOn(admin.getUniqueId()) || !admin.hasPermission(PERM)) {
                removeSidebar(admin);
                continue;
            }
            Player target = targetOf(admin);
            TargetStats ts = targets.get(target.getUniqueId());
            if (ts == null) {
                ts = new TargetStats();
                targets.put(target.getUniqueId(), ts);
            }
            ts.sample(target, tick, probe);
            if (ts.info == null) {
                removeSidebar(admin);
                actionBar.send(admin, "§cNetBar: can't read " + (target == admin ? "your" : target.getName() + "'s")
                        + " socket (" + probe.lastFailure() + "). See /netbar status");
                continue;
            }
            if (tps == -2) {
                tps = serverStats.tps();
                mspt = serverStats.mspt();
            }
            BarFormatter.Data d = new BarFormatter.Data();
            d.limits = limits;
            d.t = ts.info;
            d.sndbufCapped = ts.sndbufCapped();
            d.rwndCapped = ts.rwndCapped();
            d.loopback = ts.loopback;
            d.ipv6 = ts.ipv6;
            d.retxPerSec = ts.retxPerSec();
            d.txBps = ts.txBytesPerSec();
            d.rxBps = ts.rxBytesPerSec();
            d.pktInPerSec = ts.pktInPerSec();
            d.pktOutPerSec = ts.pktOutPerSec();
            d.tps = tps;
            d.mspt = mspt;
            d.allocMBps = processStats.allocMBps();
            d.cpuPct = processStats.cpuPct();
            d.heapUsed = processStats.heapUsed();
            d.heapMax = processStats.heapMax();
            d.gcAgoSec = processStats.secondsSinceGc();
            d.heapAfterGcPct = processStats.heapAfterGcPct();
            d.sysCpuPct = systemStats.cpuPct();
            d.sysMemUsed = systemStats.memUsed();
            d.sysMemTotal = systemStats.memTotal();
            d.speedBps = ts.speedBps;
            d.watching = target == admin ? null : target.getName();
            ts.applyVerdict(d, limits, tick);
            BarFormatter.Mode mode = settings.mode(admin.getUniqueId());
            if (mode != BarFormatter.Mode.FULL) actionBar.send(admin, BarFormatter.format(mode, d));
            if (mode == BarFormatter.Mode.FULL) {
                Sidebar sb = sidebars.get(admin.getUniqueId());
                if (sb == null || !sb.isFor(admin)) {
                    if (sb != null) sb.remove();
                    sb = new Sidebar(admin);
                    sidebars.put(admin.getUniqueId(), sb);
                    actionBar.clear(admin); // full mode lives entirely in the sidebar
                }
                sb.setTitle(BarFormatter.sidebarTitle(d));
                sb.update(BarFormatter.sidebarLines(d));
            } else {
                removeSidebar(admin);
            }
        }
    }

    private void removeSidebar(Player p) {
        Sidebar sb = sidebars.remove(p.getUniqueId());
        if (sb != null) sb.remove();
    }

    private Player targetOf(Player admin) {
        UUID w = watching.get(admin.getUniqueId());
        if (w == null) return admin;
        Player t = Bukkit.getPlayer(w);
        if (t == null || !t.isOnline()) {
            watching.remove(admin.getUniqueId());
            admin.sendMessage("§7NetBar: the player you were watching left, back to your own connection.");
            return admin;
        }
        return t;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        TargetStats ts = targets.remove(id);
        if (ts != null) ts.close(e.getPlayer());
        watching.remove(id);
        lastTrace.remove(id);
        Sidebar sb = sidebars.remove(id);
        if (sb != null) sb.remove();
    }

    // ---- commands ----

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage("§cYou don't have permission to use this.");
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase();
        if (sub.equals("toggle")) {
            Player p = requirePlayer(sender);
            if (p == null) return true;
            boolean on = settings.toggle(p.getUniqueId());
            p.sendMessage(on ? "§aNetBar on." : "§7NetBar off.");
            if (!on) {
                actionBar.clear(p);
                removeSidebar(p);
            }
        } else if (sub.equals("mode")) {
            Player p = requirePlayer(sender);
            if (p == null) return true;
            BarFormatter.Mode m = args.length > 1 ? BarFormatter.Mode.parse(args[1]) : null;
            if (m == null) {
                p.sendMessage("§7Mode: §b" + settings.mode(p.getUniqueId()).name().toLowerCase() + "§7. Use /netbar mode <classic|full|short>");
                return true;
            }
            boolean wasOff = !settings.isOn(p.getUniqueId());
            settings.setMode(p.getUniqueId(), m);
            p.sendMessage("§aNetBar mode: " + m.name().toLowerCase() + (wasOff ? " (bar turned on)." : "."));
        } else if (sub.equals("watch")) {
            Player p = requirePlayer(sender);
            if (p == null) return true;
            if (args.length < 2 || args[1].equalsIgnoreCase(p.getName())) {
                watching.remove(p.getUniqueId());
                p.sendMessage("§aNetBar: showing your own connection.");
                return true;
            }
            Player t = Bukkit.getPlayerExact(args[1]);
            if (t == null) {
                p.sendMessage("§c" + args[1] + " isn't online.");
                return true;
            }
            watching.put(p.getUniqueId(), t.getUniqueId());
            settings.turnOn(p.getUniqueId());
            p.sendMessage("§aNetBar: watching " + t.getName() + "'s connection. /netbar watch to go back.");
        } else if (sub.equals("trace")) {
            trace(sender, args);
        } else if (sub.equals("reload")) {
            reloadConfig();
            limits = Verdict.Limits.from(getConfig().getConfigurationSection("verdict"));
            sender.sendMessage("§aNetBar config reloaded.");
        } else if (sub.equals("status")) {
            for (String line : capabilityLines(sender instanceof Player ? (Player) sender : null)) sender.sendMessage(line);
        } else if (sub.equals("help") || sub.equals("hint") || sub.equals("?")) {
            Help.send(sender);
        } else {
            sender.sendMessage("§cUsage: /netbar <toggle|mode|watch|trace|status|reload|help>");
        }
        return true;
    }

    private static Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player) return (Player) sender;
        sender.sendMessage("§cOnly players can use this.");
        return null;
    }

    private void trace(final CommandSender sender, String[] args) {
        final Player target;
        if (args.length > 1) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("§c" + args[1] + " isn't online.");
                return;
            }
        } else if (sender instanceof Player) {
            target = (Player) sender;
        } else {
            sender.sendMessage("§cUsage: /netbar trace <player>");
            return;
        }
        String why = Tracepath.unsupportedReason();
        if (why != null) {
            sender.sendMessage("§cTrace isn't available on this server: " + why);
            return;
        }
        UUID key = sender instanceof Player ? ((Player) sender).getUniqueId() : new UUID(0, 0);
        Long last = lastTrace.get(key);
        if (last != null && System.currentTimeMillis() - last < TRACE_COOLDOWN_MS) {
            sender.sendMessage("§cWait a few seconds between traces.");
            return;
        }
        Channel ch = ChannelResolver.channelOf(target);
        if (ch == null || !(ch.remoteAddress() instanceof InetSocketAddress)) {
            sender.sendMessage("§cCan't find " + target.getName() + "'s address.");
            return;
        }
        final InetAddress addr = ((InetSocketAddress) ch.remoteAddress()).getAddress();
        lastTrace.put(key, System.currentTimeMillis());
        sender.sendMessage("§7Tracing to " + target.getName() + " (" + addr.getHostAddress() + "), up to 30 hops...");
        Bukkit.getScheduler().runTaskAsynchronously(this, new Runnable() {
            public void run() {
                final List<String> out = new ArrayList<String>();
                try {
                    List<Tracepath.Hop> hops = Tracepath.trace(addr, 30, 1000);
                    for (Tracepath.Hop h : hops) {
                        out.add(h.address == null
                                ? String.format("§8%2d  * no reply", h.ttl)
                                : String.format("§7%2d  §f%-15s §a%.1f ms%s", h.ttl, h.address, h.ms, h.reached ? " §e(target)" : ""));
                    }
                    Tracepath.Hop lastHop = hops.isEmpty() ? null : hops.get(hops.size() - 1);
                    if (lastHop == null || !lastHop.reached) {
                        out.add("§8Target didn't answer (home routers and firewalls often drop these probes).");
                    }
                    out.add("§8Behind a proxy this traces to the proxy, not the player.");
                } catch (Throwable t) {
                    out.add("§cTrace failed: " + t.getMessage());
                }
                Bukkit.getScheduler().runTask(NetBarPlugin.this, new Runnable() {
                    public void run() {
                        for (String s : out) sender.sendMessage(s);
                    }
                });
            }
        });
    }

    /** What works on this server, and why not when it doesn't. Shown in /netbar status and at startup. */
    private List<String> capabilityLines(Player p) {
        List<String> l = new ArrayList<String>();
        l.add("§6NetBar " + getDescription().getVersion() + " on " + Bukkit.getVersion() + ", Java " + System.getProperty("java.version"));
        l.add(mark(probe.hasKernelReader()) + "Kernel tcp_info (full)" + (probe.hasKernelReader() ? "" : " §8- " + probe.kernelError() + "; using Netty fallback (fewer fields)"));
        l.add(mark(actionBar.available()) + "Action bar §8- " + actionBar.method());
        l.add(mark(true) + "TPS §8- " + serverStats.tpsSource());
        l.add(mark(!serverStats.msptSource().equals("none")) + "MSPT §8- " + serverStats.msptSource());
        l.add(mark(!processStats.allocSource().equals("none")) + "Alloc §8- " + processStats.allocSource());
        l.add(mark(!processStats.cpuSource().equals("none")) + "CPU §8- " + processStats.cpuSource());
        String trace = Tracepath.unsupportedReason();
        l.add(mark(trace == null) + "Trace" + (trace == null ? " §8- UDP + IP_RECVERR (IPv4)" : " §8- " + trace));
        if (p != null) {
            Channel ch = ChannelResolver.channelOf(p);
            l.add(mark(ch != null) + "Your channel" + (ch == null ? " §8- not found on this server version"
                    : " §8- " + ch.getClass().getSimpleName() + " " + ch.localAddress() + " → " + ch.remoteAddress()));
            TcpInfo t = probe.read(ch);
            l.add(mark(t != null) + "Your socket" + (t == null ? " §8- " + probe.lastFailure() : " §8- read via " + t.source()));
            TargetStats ts = targets.get(p.getUniqueId());
            l.add(mark(ts != null && ts.hasPacketCounter()) + "Packet counter" + (ts == null ? " §8- turn the bar on first"
                    : ts.hasPacketCounter() ? "" : " §8- no packet_handler in the pipeline"));
            if (t != null) {
                List<String> missing = new ArrayList<String>();
                if (t.minRttUs() < 0) missing.add("queue delay");
                if (t.notsentBytes() < 0) missing.add("unsent");
                if (t.bytesAcked() < 0) missing.add("real throughput");
                if (t.pacingRate() <= 0) missing.add("pacing");
                if (t.sndbufLimitedUs() < 0) missing.add("sndbuf cap (using CWND rule)");
                if (t.rwndLimitedUs() < 0) missing.add("rwnd cap");
                if (t.congestion() == null) missing.add("congestion control");
                l.add(mark(missing.isEmpty()) + "Kernel fields" + (missing.isEmpty() ? " §8- all present"
                        : " §8- not available, left off the bar: " + join(missing)));
            }
            if (ts != null && !ts.checks().isEmpty()) {
                l.add((!ts.isOpen() ? "§c✘ Problem" : ts.hasWarnings() ? "§e✔ Could be better" : "§a✔ Everything is alright")
                        + " §7- health checks for your connection:");
                for (Verdict.Check c : ts.checks()) {
                    String m = c.level == Verdict.Level.SKIP ? "§8- " : c.level == Verdict.Level.OK ? "§a✔ "
                            : c.level == Verdict.Level.WARN ? "§e~ " : "§c✘ ";
                    l.add("  " + m + "§f" + c.name + " §7" + c.detail);
                }
            } else if (p != null) {
                l.add("§7Health checks appear once your bar is on.");
            }
            l.add("§7Bar: " + (settings.isOn(p.getUniqueId()) ? "on" : "off") + ", mode " + settings.mode(p.getUniqueId()).name().toLowerCase()
                    + (watching.containsKey(p.getUniqueId()) ? ", watching someone else" : ""));
        }
        l.add("§8System congestion control default: " + CongestionControl.label(CongestionControl.systemDefault()));
        for (String line : ProxyDetect.describe(p)) l.add(line);
        return l;
    }

    private static String mark(boolean ok) {
        return ok ? "§a✔ §f" : "§c✘ §f";
    }

    private static String join(List<String> parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) {
            if (b.length() > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<String>();
        if (!sender.hasPermission(PERM)) return out;
        if (args.length == 1) {
            for (String s : SUBCOMMANDS) if (s.startsWith(args[0].toLowerCase())) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("mode")) {
            for (String s : MODES) if (s.startsWith(args[1].toLowerCase())) out.add(s);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("watch") || args[0].equalsIgnoreCase("trace"))) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
            }
        }
        return out;
    }
}
