package com.kotsasmin.netbar;

import java.util.Locale;

/**
 * Builds the action bar as a §-coloured string, which every server version can send.
 *
 * The verdict slot (where the stream bar shows "Open") is the health verdict, see Verdict:
 * green ✔ when every check passes, red ✘ when any fails; full and short also list what failed.
 *
 * CLASSIC (default) is the layout from archivePedro's streams:
 *   RTT 89.6±2.0ms | MSS jumbo (8948/7643 adv:8948) | CC bbr v1 | CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB
 *   | Open | ~138472 KB/s | Alloc 565.8 MB/s | CPU 7.6% | ⚠ sndbuf cap | fly:2.0
 * FULL keeps that line and adds a sidebar with queue delay, header overhead, pacing, real
 * throughput, unsent backlog, retransmits, packets/s, TPS/MSPT and every warning, one per line.
 * SHORT keeps only the essentials on one line.
 *
 * Anything this server or kernel can't provide (value -1) is left off instead of showing junk.
 * "~KB/s" is CWND / RTT, the throughput the window allows, which is how the stream bar computes
 * it (13.0 MB / 96.3 ms ≈ 138k KB/s). Units are binary (1 KB = 1024 B).
 */
public final class BarFormatter {
    public enum Mode {
        CLASSIC, FULL, SHORT;

        static Mode parse(String s) {
            if (s == null) return null;
            for (Mode m : values()) if (m.name().equalsIgnoreCase(s)) return m;
            return null;
        }
    }

    /** Everything one bar needs. Negative numbers mean "not available here". */
    public static final class Data {
        public TcpInfo t;
        public boolean sndbufCapped;
        public int rwndCapped = -1;
        public boolean loopback;
        public double retxPerSec = -1, txBps = -1, rxBps = -1, pktInPerSec = -1, pktOutPerSec = -1;
        public double tps = -1, mspt = -1, allocMBps = -1, cpuPct = -1, speedBps;
        public String watching; // name of the player being watched, or null for yourself
        public boolean open = true;                       // health verdict
        public java.util.List<String> failed = new java.util.ArrayList<String>(); // failing check names
    }

    /** MSS above a standard 1500-MTU Ethernet segment means a jumbo-frame (or loopback) path. */
    public static final long STANDARD_MAX_MSS = 1460;
    /** Ethernet framing on the wire per packet: 14 header + 4 FCS + 8 preamble + 12 inter-frame gap. */
    static final int ETHERNET_OVERHEAD = 38;

    private static final String LABEL = "§7", SEP = " §8| ", GREEN = "§a", AQUA = "§b", RED = "§c",
            PURPLE = "§d", YELLOW = "§e", WHITE = "§f", GOLD = "§6";

    private BarFormatter() {}

    /**
     * The action bar line. CLASSIC and FULL show the stream layout (FULL also says which checks
     * failed; its extra values go in the sidebar, see {@link #sidebarLines}). SHORT is compact.
     */
    public static String format(Mode mode, Data d) {
        StringBuilder b = new StringBuilder(256);
        TcpInfo t = d.t;
        boolean shortMode = mode == Mode.SHORT;
        if (d.watching != null) b.append(YELLOW).append('[').append(d.watching).append("] ");

        // RTT (+ queue delay in short mode, where there's no sidebar)
        b.append(LABEL).append("RTT ").append(rttColor(t.rttUs())).append(ms(t.rttUs()));
        if (!shortMode) b.append(LABEL).append('±').append(ms(t.rttVarUs()));
        b.append(LABEL).append("ms");
        if (shortMode && t.queueDelayUs() >= 0) b.append(' ').append(queueColor(t.queueDelayUs())).append('+').append(ms(t.queueDelayUs())).append(LABEL).append("ms q");

        // MSS
        boolean jumbo = t.sndMss() > STANDARD_MAX_MSS;
        b.append(SEP).append(LABEL).append("MSS ").append(jumbo ? GREEN + "jumbo" : AQUA + "normal");
        if (!shortMode) b.append(LABEL).append(" (").append(t.sndMss()).append('/').append(t.rcvMss()).append(" adv:").append(t.advMss()).append(')');

        // Congestion control
        b.append(SEP).append(LABEL).append("CC ").append(ccColor(t)).append(CongestionControl.label(t.congestion()));

        // CWND
        b.append(SEP).append(LABEL).append("CWND ").append(GREEN).append(size(t.cwndBytes()));

        // Buffers
        if (!shortMode) {
            b.append(SEP).append(LABEL).append("Buf S:").append(AQUA).append(size(t.sndBuf()))
                    .append(LABEL).append(" R:").append(AQUA).append(size(t.rcvBuf()));
        }

        // Health verdict: green ✔, or red ✘ (+ what failed outside classic mode)
        b.append(SEP).append(verdict(d, mode != Mode.CLASSIC));

        if (!shortMode) {
            b.append(SEP).append(LABEL).append('~').append(windowRateKBps(t)).append(" KB/s");
            if (d.allocMBps >= 0) b.append(SEP).append(LABEL).append("Alloc ").append(AQUA).append(f("%.1f MB/s", d.allocMBps));
            if (d.cpuPct >= 0) b.append(SEP).append(LABEL).append("CPU ").append(pctColor(d.cpuPct)).append(f("%.1f%%", d.cpuPct));
        } else {
            if (d.retxPerSec >= 0) b.append(SEP).append(LABEL).append("retx ").append(d.retxPerSec > 0 ? RED : GREEN).append(f("%.0f", d.retxPerSec)).append(LABEL).append("/s");
            if (d.tps >= 0) b.append(SEP).append(LABEL).append("TPS ").append(tpsColor(d.tps)).append(f("%.1f", d.tps));
        }

        if (d.sndbufCapped) b.append(SEP).append(GOLD).append("⚠ sndbuf cap");
        b.append(SEP).append(LABEL).append("fly:").append(WHITE).append(f("%.1f", d.speedBps));
        return b.toString();
    }

    /**
     * FULL mode's sidebar: one value per line, top to bottom. Values this server can't provide are
     * left out. Each line stays under 32 visible characters so it fits the 1.8 - 1.12 limit.
     */
    public static java.util.List<String> sidebarLines(Data d) {
        java.util.List<String> l = new java.util.ArrayList<String>();
        TcpInfo t = d.t;
        l.add(verdict(d, true));
        l.add(LABEL + "RTT " + rttColor(t.rttUs()) + ms(t.rttUs()) + LABEL + " ±" + ms(t.rttVarUs()) + " ms");
        if (t.queueDelayUs() >= 0) l.add(LABEL + "Queue " + queueColor(t.queueDelayUs()) + "+" + ms(t.queueDelayUs()) + LABEL + " ms");
        boolean jumbo = t.sndMss() > STANDARD_MAX_MSS;
        l.add(LABEL + "MSS " + (jumbo ? GREEN + "jumbo " : AQUA + "normal ") + LABEL + t.sndMss() + "/" + t.rcvMss());
        if (t.pmtu() > 0 && t.sndMss() > 0 && t.pmtu() > t.sndMss()) {
            l.add(LABEL + "Headers " + WHITE + f("%.1f%%", headerOverheadPct(t, d.loopback)) + LABEL + " MTU " + t.pmtu());
        }
        l.add(LABEL + "CC " + ccColor(t) + CongestionControl.label(t.congestion()));
        if (t.pacingRate() > 0) l.add(LABEL + "Pace " + WHITE + rate(t.pacingRate()));
        l.add(LABEL + "CWND " + GREEN + size(t.cwndBytes()) + LABEL + " ~" + windowRateKBps(t) + " KB/s");
        l.add(LABEL + "Buf S:" + AQUA + size(t.sndBuf()) + LABEL + " R:" + AQUA + size(t.rcvBuf()));
        if (d.txBps >= 0 && d.rxBps >= 0) l.add(LABEL + "Real " + WHITE + "↑" + kb(d.txBps) + " ↓" + kb(d.rxBps) + LABEL + " KB/s");
        if (t.notsentBytes() >= 0) l.add(LABEL + "Unsent " + (t.notsentBytes() > 0 ? YELLOW : WHITE) + size(t.notsentBytes()));
        if (d.retxPerSec >= 0) l.add(LABEL + "Retx " + (d.retxPerSec > 0 ? RED : GREEN) + f("%.0f", d.retxPerSec) + LABEL + "/s lost " + (t.lost() > 0 ? RED : GREEN) + t.lost());
        if (d.pktInPerSec >= 0 && d.pktOutPerSec >= 0) l.add(LABEL + "Packets " + WHITE + "↑" + Math.round(d.pktOutPerSec) + " ↓" + Math.round(d.pktInPerSec) + LABEL + "/s");
        if (d.tps >= 0) l.add(LABEL + "TPS " + tpsColor(d.tps) + f("%.1f", d.tps) + (d.mspt >= 0 ? LABEL + " MSPT " + msptColor(d.mspt) + f("%.1f", d.mspt) : ""));
        String warn = (d.sndbufCapped ? "sndbuf " : "") + (d.rwndCapped == 1 ? "rwnd" : "");
        if (!warn.isEmpty()) l.add(GOLD + "⚠ cap: " + warn.trim());
        return l;
    }

    private static String verdict(Data d, boolean withReasons) {
        if (d.open) return GREEN + "✔";
        String s = RED + "✘";
        if (withReasons && !d.failed.isEmpty()) s += " " + join(d.failed);
        return s;
    }

    private static String f(String fmt, Object... a) {
        return String.format(Locale.ROOT, fmt, a);
    }

    private static String ccColor(TcpInfo t) {
        return CongestionControl.isBbr(t.congestion()) ? PURPLE : WHITE;
    }

    private static String queueColor(long us) {
        return us >= 100_000 ? RED : us >= 30_000 ? YELLOW : GREEN;
    }

    private static String tpsColor(double tps) {
        return tps >= 19.5 ? GREEN : tps >= 18 ? YELLOW : RED;
    }

    private static String msptColor(double mspt) {
        return mspt <= 40 ? GREEN : mspt <= 50 ? YELLOW : RED;
    }

    /** CWND bytes divided by smoothed RTT, in KiB/s. */
    public static long windowRateKBps(TcpInfo t) {
        double rttSec = Math.max(t.rttUs(), 1) / 1_000_000.0;
        return Math.round(t.cwndBytes() / rttSec / 1024.0);
    }

    /**
     * Share of each full-size packet on the wire that isn't payload: IP + TCP headers and options
     * (path MTU minus MSS) plus Ethernet framing, which loopback doesn't have.
     */
    public static double headerOverheadPct(TcpInfo t, boolean loopback) {
        long hdr = t.pmtu() - t.sndMss();
        int eth = loopback ? 0 : ETHERNET_OVERHEAD;
        return (hdr + eth) * 100.0 / (t.pmtu() + eth);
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

    static String rate(long bytesPerSec) {
        if (bytesPerSec < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB/s", bytesPerSec / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0));
    }

    private static String kb(double bytesPerSec) {
        return String.format(Locale.ROOT, "%.1f", bytesPerSec / 1024.0);
    }

    private static String rttColor(long us) {
        return us < 30_000 ? GREEN : us < 80_000 ? YELLOW : RED;
    }

    private static String join(java.util.List<String> parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) {
            if (b.length() > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
    }

    private static String pctColor(double p) {
        return p < 50 ? GREEN : p < 80 ? YELLOW : RED;
    }
}
