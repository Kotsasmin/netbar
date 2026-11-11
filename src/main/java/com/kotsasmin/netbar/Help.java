package com.kotsasmin.netbar;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /netbar help */
final class Help {
    private static final String[] LINES = {
            "§6netbar",
            "§b/netbar toggle §7on/off",
            "§b/netbar mode classic|full|short §7pick a look (turns it on too)",
            "§b/netbar watch <player> §7see someone elses connection, no name to go back",
            "§b/netbar trace [player] §7hops to a player",
            "§b/netbar status §7whats working here + every check",
            "§b/netbar reload §7reload config",
            "§agreen §7fine, §eyellow §7could be better, §cred §7bad, §baqua §7just info",
            "§fRTT §7ping the kernel sees, the ± is jitter",
            "§fQueue §7extra delay from full buffers (bufferbloat)",
            "§fMSS §7packet size, jumbo = big packets (proxy link or localhost)",
            "§fHdr §7how much of each packet is headers",
            "§fCC §7congestion control, you want bbr",
            "§fCWND §7how much can be in flight, ~KB/s is the most it allows",
            "§fBuf §7socket buffers",
            "§fReal §7actual up/down right now",
            "§fRetx §7resent packets per sec, lost = lost right now, unsent = stuck in the socket",
            "§fPackets §7mc packets per sec",
            "§fTPS MSPT §7server tick speed",
            "§fAlloc CPU Heap §7the servers jvm, heap colour is how full it is after gc",
            "§fSys §7the whole machine",
            "§fFly §7how fast youre moving",
            "§f⚠ cap §7a buffer is full and slowing things down",
            "§8stuff your server cant measure just doesnt show up",
    };

    static void send(CommandSender s) {
        for (String l : LINES) s.sendMessage(l);
        for (String l : ProxyDetect.describe(s instanceof Player ? (Player) s : null)) s.sendMessage(l);
    }
}
