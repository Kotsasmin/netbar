package com.kotsasmin.netbar;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

/** /netbar help: what every field on the bar means. */
final class Help {
    private static final String[][] LINES = {
            {"RTT a±b ms", "Kernel's smoothed round-trip time to the other end of this connection, ± its variation. Green <30 ms, yellow <80 ms, red above."},
            {"MSS jumbo/normal (S/R adv:A)", "Largest TCP payload per packet. S = what we send, R = kernel's estimate of what the other side sends, adv = what we announced. jumbo = above 1460, i.e. a 9000-MTU (or loopback) path; normal = standard 1500-MTU internet."},
            {"CC", "Congestion-control algorithm this socket uses: bbr v1 (mainline), bbr v3 (Google module), bbr v2 (alpha), cubic, reno..."},
            {"CWND", "Congestion window: how much data may be in flight before waiting for ACKs (segments × MSS)."},
            {"Buf S: R:", "Socket send / receive buffer sizes as the kernel reports them (Linux reports double what was requested)."},
            {"Open", "Congestion state: Open (healthy), Disorder (reordering/dup ACKs), CWR (slowed after ECN), Recovery (fast retransmit), Loss (timeout)."},
            {"~KB/s", "CWND ÷ RTT: the most the current window allows per second. A ceiling, not measured traffic."},
            {"Alloc", "How fast the server's JVM allocates memory (MB/s, rolling 1 s, updated every tick). High values mean more garbage collection."},
            {"CPU", "Server process CPU time as a share of all cores (rolling 1 s, updated every tick)."},
            {"⚠ sndbuf cap", "The kernel held back sending because the send buffer was full (checked every tick, kept up for 1 s). Raise SO_SNDBUF / net.core.wmem_max."},
            {"fly:N", "Your 3D movement speed in blocks/s, measured every tick (walking ≈ 4.3, sprinting ≈ 5.6, creative flying ≈ 10.9)."},
    };

    static void send(CommandSender s) {
        s.sendMessage(Component.text("NetBar: /netbar toggle · /netbar status · /netbar help", NamedTextColor.GOLD));
        for (String[] l : LINES) {
            s.sendMessage(Component.text(l[0], NamedTextColor.AQUA)
                    .append(Component.text(" — " + l[1], NamedTextColor.GRAY)));
        }
        s.sendMessage(Component.text("Behind a proxy (Velocity/Bungee) the bar shows the proxy ↔ this server link, which is where jumbo frames show up.",
                NamedTextColor.DARK_GRAY));
    }
}
