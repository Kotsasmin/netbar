package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.net.InetSocketAddress;

/**
 * Works out whether this server sits behind a proxy, which changes what the network fields mean:
 * the socket NetBar measures then goes to the proxy, not to the player.
 *
 * From config: Velocity forwarding (config/paper-global.yml proxies.velocity.enabled, or
 * paper.yml settings.velocity-support.enabled on older Paper), or BungeeCord (spigot.yml
 * settings.bungeecord). Per player: the address the proxy forwarded (the player's real IP)
 * differs from the remote address of the socket.
 */
final class ProxyDetect {
    /** Fields that describe the proxy link when there's a proxy. */
    static final String LINK_FIELDS = "RTT, jitter, queue, MSS, header overhead, CC/pace, CWND, ~KB/s, buffers, real ↑↓, retransmits/lost, unsent, sndbuf/rwnd cap and /netbar trace";
    /** Fields that stay exact either way. */
    static final String SERVER_FIELDS = "TPS, MSPT, CPU, Alloc, heap/GC, Sys CPU/RAM, packets/s and fly";

    private ProxyDetect() {}

    /** "Velocity", "BungeeCord" or null, from the server's own config files. */
    static String fromConfig() {
        try {
            if (yamlBool("config/paper-global.yml", "proxies.velocity.enabled")) return "Velocity";
            if (yamlBool("paper.yml", "settings.velocity-support.enabled")) return "Velocity";
        } catch (Throwable ignored) {
        }
        try {
            if (Bukkit.spigot().getConfig().getBoolean("settings.bungeecord", false)) return "BungeeCord";
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** True when this player's socket goes somewhere other than the player's own address. */
    static boolean playerViaProxy(Player p) {
        try {
            Channel ch = ChannelResolver.channelOf(p);
            InetSocketAddress real = p.getAddress();
            if (ch == null || real == null || !(ch.remoteAddress() instanceof InetSocketAddress)) return false;
            InetSocketAddress sock = (InetSocketAddress) ch.remoteAddress();
            return sock.getAddress() != null && real.getAddress() != null && !sock.getAddress().equals(real.getAddress());
        } catch (Throwable e) {
            return false;
        }
    }

    /** Lines for the end of /netbar help and /netbar status. */
    static String[] describe(Player viewer) {
        String type = fromConfig();
        boolean viaProxy = viewer != null && playerViaProxy(viewer);
        if (type == null && !viaProxy) {
            return new String[]{"§8No proxy detected: every field is your own connection to this server."};
        }
        String who = type != null ? type : "a proxy";
        String how = type != null && viaProxy ? "config + your socket" : type != null ? "server config" : "your socket goes to a different address than yours";
        return new String[]{
                "§6Proxy detected: §e" + who + " §8(" + how + ")",
                "§7These show the §fproxy ↔ this server §7link, not the player's internet: §b" + LINK_FIELDS + "§7.",
                "§7These are this server and exact either way: §b" + SERVER_FIELDS + "§7.",
        };
    }

    private static boolean yamlBool(String path, String key) {
        File f = new File(path);
        return f.isFile() && YamlConfiguration.loadConfiguration(f).getBoolean(key, false);
    }
}
