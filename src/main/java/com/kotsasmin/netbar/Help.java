package com.kotsasmin.netbar;

import org.bukkit.command.CommandSender;

/** /netbar help: commands and what every field on the bar means. */
final class Help {
    private static final String[][] FIELDS = {
            {"RTT a±b ms", "kernel's smoothed round trip to the other end, ± variation. Includes delayed ACKs, so it can sit above a plain ping."},
            {"+x ms q", "queue delay (bufferbloat): RTT minus the lowest RTT seen. Time spent waiting in buffers along the path."},
            {"MSS jumbo/normal (S/R adv:A)", "biggest TCP payload per packet: we send / they send / we announced. jumbo = above 1460 (9000-MTU or loopback)."},
            {"hdr x%", "share of each full packet that's headers: IP+TCP (path MTU − MSS) plus 38 B of Ethernet framing (none on loopback)."},
            {"CC", "congestion control on this socket: bbr v1 (mainline), bbr v3 (Google module), cubic, reno... pace = kernel pacing rate."},
            {"CWND", "congestion window: data allowed in flight before waiting for ACKs."},
            {"Buf S: R:", "socket send/receive buffers as the kernel reports them (Linux shows double what was asked for)."},
            {"✔ / ✘", "health verdict over TCP state, RTT, jitter, queue delay, retransmits, congestion control, buffer caps, unsent, TPS, MSPT, CPU. Green ✔ = all good, yellow ✔ = could be better (e.g. cubic instead of BBR), red ✘ = problem. Limits in config.yml, details in /netbar status."},
            {"~KB/s", "CWND ÷ RTT: the most the window allows. A ceiling, not real traffic."},
            {"real ↑ ↓", "actual bytes/s acknowledged out and received in, over the last second."},
            {"unsent", "bytes queued in the socket that TCP hasn't sent yet."},
            {"retx /s, lost", "retransmitted segments per second, and segments the kernel currently counts as lost."},
            {"pkt ↑ ↓", "Minecraft packets per second out and in on this connection."},
            {"TPS / ms", "server ticks per second and milliseconds per tick (MSPT)."},
            {"Alloc, CPU", "JVM allocation rate and server CPU share, rolling 1 s."},
            {"Sys (full)", "whole machine: CPU busy % of all cores and RAM used/total (page cache counts as free), like top and free."},
            {"Heap (full)", "JVM heap used / max. Climbs as the server allocates, drops when garbage collection runs; GC Xs ago = time since the last one."},
            {"⚠ sndbuf cap", "the kernel held back sending because the send buffer was full."},
            {"⚠ rwnd cap", "the other side's receive window was the limit."},
            {"fly:N", "movement speed in blocks/s (walk ≈ 4.3, sprint ≈ 5.6, creative fly ≈ 10.9)."},
    };

    static void send(CommandSender s) {
        s.sendMessage("§6NetBar commands:");
        s.sendMessage("§b/netbar toggle §7- bar on/off for you (off by default, saved)");
        s.sendMessage("§b/netbar mode <classic|full|short> §7- classic = stream bar, full = sidebar with every value, short = compact (saved, turns the bar on)");
        s.sendMessage("§b/netbar watch [player] §7- show someone else's connection (turns the bar on); no name = back to yours");
        s.sendMessage("§b/netbar trace [player] §7- per-hop path to a player (UDP, no root needed)");
        s.sendMessage("§b/netbar status §7- what works on this server, and every health check");
        s.sendMessage("§b/netbar reload §7- reload config.yml limits");
        s.sendMessage("§6Colours: §agreen §7= good, §eyellow §7= OK but could be better (turns ✔ yellow), §cred §7= bad (turns it into ✘). §bAqua §7= just info.");
        s.sendMessage("§6Fields:");
        for (String[] f : FIELDS) s.sendMessage("§b" + f[0] + " §7- " + f[1]);
        s.sendMessage("§8Fields this server can't provide are left off.");
        for (String line : ProxyDetect.describe(s instanceof org.bukkit.entity.Player ? (org.bukkit.entity.Player) s : null)) s.sendMessage(line);
    }
}
