package com.kotsasmin.netbar;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

import java.util.Locale;

/**
 * Builds the action bar in the same layout as the one on archivePedro's streams:
 *
 * RTT 89.6±2.0ms | MSS jumbo (8948/7643 adv:8948) | CC bbr v3 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | Open
 *   | ~138472 KB/s | Alloc 565.8 MB/s | CPU 7.6% | ⚠ sndbuf cap | fly:2
 *
 * The "~KB/s" figure is CWND / RTT (the throughput the congestion window allows), which is what the
 * stream bar shows: e.g. 13.0 MB / 96.3 ms = ~138k KB/s. Units are binary (1 KB = 1024 B).
 */
public final class BarFormatter {
    /** MSS above a standard 1500-MTU Ethernet segment means a jumbo-frame (or loopback) path. */
    public static final long STANDARD_MAX_MSS = 1460;

    private static final TextColor LABEL = NamedTextColor.GRAY;
    private static final TextColor SEP = NamedTextColor.DARK_GRAY;

    private BarFormatter() {}

    /** @param flyBps the player's 3D movement speed in blocks per second */
    public static Component format(TcpInfo t, boolean sndbufCapped, double allocMBps, double cpuPct, double flyBps) {
        TextComponent.Builder b = Component.text();

        // RTT a±b ms
        b.append(lbl("RTT ")).append(val(ms(t.rttUs()), rttColor(t.rttUs())))
                .append(lbl("±" + ms(t.rttVarUs()) + "ms"));
        sep(b);

        // MSS jumbo/normal (snd/rcv adv:adv)
        boolean jumbo = t.sndMss() > STANDARD_MAX_MSS;
        b.append(lbl("MSS ")).append(val(jumbo ? "jumbo" : "normal", jumbo ? NamedTextColor.GREEN : NamedTextColor.AQUA))
                .append(lbl(" (" + t.sndMss() + "/" + t.rcvMss() + " adv:" + t.advMss() + ")"));
        sep(b);

        // Congestion control (bbr v1/v3, cubic, ...)
        b.append(lbl("CC ")).append(val(CongestionControl.label(t.congestion()),
                CongestionControl.isBbr(t.congestion()) ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.WHITE));
        sep(b);

        // CWND
        b.append(lbl("CWND ")).append(val(size(t.cwndBytes()), NamedTextColor.GREEN));
        sep(b);

        // Buf S: R:
        b.append(lbl("Buf S:")).append(val(size(t.sndBuf()), NamedTextColor.AQUA))
                .append(lbl(" R:")).append(val(size(t.rcvBuf()), NamedTextColor.AQUA));
        sep(b);

        // Congestion state
        b.append(val(TcpInfo.caStateName(t.caState()), caColor(t.caState())));
        sep(b);

        // ~KB/s = CWND / RTT
        b.append(lbl("~" + windowRateKBps(t) + " KB/s"));
        sep(b);

        // Alloc / CPU
        b.append(lbl("Alloc ")).append(val(String.format(Locale.ROOT, "%.1f MB/s", allocMBps), NamedTextColor.AQUA));
        sep(b);
        b.append(lbl("CPU ")).append(val(String.format(Locale.ROOT, "%.1f%%", cpuPct), pctColor(cpuPct)));

        if (sndbufCapped) {
            sep(b);
            b.append(val("⚠ sndbuf cap", NamedTextColor.GOLD));
        }
        sep(b);
        b.append(lbl("fly:")).append(val(String.format(Locale.ROOT, "%.1f", flyBps), NamedTextColor.WHITE));
        return b.build();
    }

    /** CWND bytes divided by smoothed RTT, in KiB/s. */
    public static long windowRateKBps(TcpInfo t) {
        double rttSec = Math.max(t.rttUs(), 1) / 1_000_000.0;
        return Math.round(t.cwndBytes() / rttSec / 1024.0);
    }

    static String ms(long us) {
        return String.format(Locale.ROOT, "%.1f", us / 1000.0);
    }

    /** 244.7 KB / 13.0 MB style, binary units, as on the stream bar. */
    static String size(long bytes) {
        if (bytes < 0) return "?";
        if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static TextColor rttColor(long us) {
        if (us < 30_000) return NamedTextColor.GREEN;
        if (us < 80_000) return NamedTextColor.YELLOW;
        return NamedTextColor.RED;
    }

    private static TextColor caColor(int s) {
        return switch (s) {
            case 0 -> NamedTextColor.GREEN;
            case 1, 2 -> NamedTextColor.YELLOW;
            case 3 -> NamedTextColor.GOLD;
            default -> NamedTextColor.RED;
        };
    }

    private static TextColor pctColor(double p) {
        if (p < 50) return NamedTextColor.GREEN;
        if (p < 80) return NamedTextColor.YELLOW;
        return NamedTextColor.RED;
    }

    private static Component lbl(String s) {
        return Component.text(s, LABEL);
    }

    private static Component val(String s, TextColor c) {
        return Component.text(s, c);
    }

    private static void sep(TextComponent.Builder b) {
        b.append(Component.text(" | ", SEP));
    }
}
