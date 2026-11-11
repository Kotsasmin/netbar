package com.kotsasmin.netbar;

import java.util.Locale;

/**
 * Builds the action bar as a §-coloured string, which every server version can send.
 *
 * The verdict slot (where the stream bar shows "Open") is the health verdict, see Verdict:
 * green ✔ when every check is good, yellow ✔ when something could be better, red ✘ when
 * something is bad; full and short also list which checks.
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
        public boolean ipv6;
        public double retxPerSec = -1, txBps = -1, rxBps = -1, pktInPerSec = -1, pktOutPerSec = -1;
        public double tps = -1, mspt = -1, allocMBps = -1, cpuPct = -1, speedBps;
        public long heapUsed = -1, heapMax = -1;   // bytes
        public double gcAgoSec = -1;             // seconds since the last GC, -1 = none seen yet
        public double sysCpuPct = -1;            // whole machine
        public long sysMemUsed = -1, sysMemTotal = -1;
        public double heapAfterGcPct = -1;       // heap left after the last GC, % of max

        double sysRamPct() {
            return sysMemTotal <= 0 || sysMemUsed < 0 ? -1 : sysMemUsed * 100.0 / sysMemTotal;
        }
        public String watching; // name of the player being watched, or null for yourself
        public Verdict.Limits limits = new Verdict.Limits(); // drives the colours, same as the verdict
        public boolean open = true;                       // health verdict: false = red ✘
        public java.util.List<String> failed = new java.util.ArrayList<String>(); // red checks
        public java.util.List<String> warned = new java.util.ArrayList<String>(); // yellow checks
    }

    /** MSS above a standard 1500-MTU Ethernet segment means a jumbo-frame (or loopback) path. */
    public static final long STANDARD_MAX_MSS = 1460;
    /** Ethernet framing on the wire per packet: 14 header + 4 FCS + 8 preamble + 12 inter-frame gap. */
    static final int ETHERNET_OVERHEAD = 38;

    /** Sidebar labels are white: grey is unreadable over bright sky. */
    private static final String SIDE_LABEL = "§f";
    private static final double GIB = 1024.0 * 1024.0 * 1024.0;
    private static final String LABEL = "§7", SEP = " §8| ", GREEN = "§a", AQUA = "§b", RED = "§c",
            YELLOW = "§e", WHITE = "§f", GOLD = "§6";

    private BarFormatter() {}

    /**
     * The action bar line. CLASSIC and FULL show the stream layout (FULL also says which checks
     * failed; its extra values go in the sidebar, see {@link #sidebarLines}). SHORT is compact.
     */
    public static String format(Mode mode, Data d) {
        StringBuilder b = new StringBuilder(256);
        TcpInfo t = d.t;
        boolean shortMode = mode == Mode.SHORT;
        if (d.watching != null) b.append(GOLD).append('[').append(d.watching).append("] ");

        // RTT (+ queue delay in short mode, where there's no sidebar)
        b.append(LABEL).append("RTT ").append(rttColor(t.rttUs(), d.limits)).append(ms(t.rttUs()));
        if (!shortMode) b.append(LABEL).append('±').append(jitterColor(t.rttVarUs(), d.limits)).append(ms(t.rttVarUs()));
        b.append(LABEL).append("ms");
        if (shortMode && t.queueDelayUs() >= 0) b.append(' ').append(queueColor(t.queueDelayUs(), d.limits)).append('+').append(ms(t.queueDelayUs())).append(LABEL).append("ms q");

        // MSS
        boolean jumbo = t.sndMss() > STANDARD_MAX_MSS;
        b.append(SEP).append(LABEL).append("MSS ").append(AQUA).append(jumbo ? "jumbo" : "normal");
        if (!shortMode) b.append(LABEL).append(" (").append(t.sndMss()).append('/').append(t.rcvMss()).append(" adv:").append(t.advMss()).append(')');

        // Congestion control
        b.append(SEP).append(LABEL).append("CC ").append(ccColor(t, d.limits)).append(CongestionControl.label(t.congestion()));

        // CWND
        b.append(SEP).append(LABEL).append("CWND ").append(AQUA).append(size(t.cwndBytes()));

        // Buffers
        if (!shortMode) {
            b.append(SEP).append(LABEL).append("Buf S:").append(AQUA).append(size(t.sndBuf()))
                    .append(LABEL).append(" R:").append(AQUA).append(size(t.rcvBuf()));
        }

        // Health verdict: green ✔, yellow ✔ (could be better), red ✘ (+ which checks outside classic)
        b.append(SEP).append(verdict(d, mode != Mode.CLASSIC));

        if (!shortMode) {
            b.append(SEP).append(LABEL).append('~').append(windowRateKBps(t)).append(" KB/s");
            if (d.allocMBps >= 0) b.append(SEP).append(LABEL).append("Alloc ").append(allocColor(d.allocMBps, d.limits)).append(f("%.1f MB/s", d.allocMBps));
            if (d.cpuPct >= 0) b.append(SEP).append(LABEL).append("CPU ").append(cpuColor(d.cpuPct, d.limits)).append(f("%.1f%%", d.cpuPct));
            if (d.mspt >= 0) b.append(SEP).append(LABEL).append("MSPT ").append(msptColor(d.mspt, d.limits)).append(f("%.1f", d.mspt)).append(LABEL).append("ms");
        } else {
            if (d.retxPerSec >= 0) b.append(SEP).append(LABEL).append("retx ").append(retxColor(d.retxPerSec, d.limits)).append(f("%.0f", d.retxPerSec)).append(LABEL).append("/s");
            if (d.tps >= 0) b.append(SEP).append(LABEL).append("TPS ").append(tpsColor(d.tps, d.limits)).append(f("%.1f", d.tps));
        }

        if (d.sndbufCapped) b.append(SEP).append(RED).append("⚠ sndbuf cap");
        b.append(SEP).append(LABEL).append("fly:").append(WHITE).append(f("%.1f", d.speedBps));
        return b.toString();
    }

    /**
     * FULL mode: everything in one sidebar, one value per line (max 15). The title is the
     * verdict (see {@link #sidebarTitle}). Labels and units are white, every number is coloured:
     * green/yellow/red when it's graded, aqua otherwise. Values this server can't provide are
     * left out. Lines stay under 32 visible characters for the 1.8 - 1.12 limit.
     */
    public static java.util.List<String> sidebarLines(Data d) {
        java.util.List<String> l = new java.util.ArrayList<String>();
        TcpInfo t = d.t;
        final String W = SIDE_LABEL, N = AQUA;
        java.util.List<String> problems = problemLines(d);
        l.addAll(problems);
        if (d.watching != null) l.add(W + "Watching " + GOLD + d.watching);
        l.add(W + "RTT " + rttColor(t.rttUs(), d.limits) + ms(t.rttUs()) + W + " ± " + jitterColor(t.rttVarUs(), d.limits) + ms(t.rttVarUs()) + W + " ms");
        if (t.queueDelayUs() >= 0) l.add(W + "Queue " + queueColor(t.queueDelayUs(), d.limits) + "+" + ms(t.queueDelayUs()) + W + " ms");
        boolean jumbo = t.sndMss() > STANDARD_MAX_MSS;
        l.add(W + "MSS " + AQUA + (jumbo ? "jumbo " : "normal ") + N + t.sndMss() + W + "/" + N + t.rcvMss() + W + " adv " + N + t.advMss());
        l.add(W + "Hdr " + N + f("%.2f%%", headerOverheadPct(t, d.loopback, d.ipv6)) + W + " " + N + headerBytes(t, d.ipv6) + W + "B MTU " + N + t.pmtu());
        l.add(W + "CC " + ccColor(t, d.limits) + CongestionControl.label(t.congestion()) + (t.pacingRate() > 0 ? W + " pace " + rateColored(N, W, t.pacingRate()) : ""));
        l.add(W + "CWND " + sizeColored(N, W, t.cwndBytes()) + W + " ~" + N + windowRateKBps(t) + W + " KB/s");
        l.add(W + "Buf S:" + sizeColored(N, W, t.sndBuf()) + W + " R:" + sizeColored(N, W, t.rcvBuf()));
        if (d.txBps >= 0 && d.rxBps >= 0) l.add(W + "Real ↑" + N + kb(d.txBps) + W + " ↓" + N + kb(d.rxBps) + W + " KB/s");
        if (d.retxPerSec >= 0 || t.notsentBytes() >= 0) {
            l.add((d.retxPerSec >= 0 ? W + "Retx " + retxColor(d.retxPerSec, d.limits) + f("%.0f", d.retxPerSec) + W + "/s lost " + (t.lost() > 0 ? YELLOW : GREEN) + t.lost() + " " : "")
                    + (t.notsentBytes() >= 0 ? W + "unsent " + sizeColored(unsentColor(t.notsentBytes(), d.limits), W, t.notsentBytes()) : ""));
        }
        if (d.pktInPerSec >= 0 && d.pktOutPerSec >= 0) {
            l.add(W + "Packets ↑" + packetsColor(d.pktOutPerSec, d.limits) + Math.round(d.pktOutPerSec)
                    + W + " ↓" + packetsColor(d.pktInPerSec, d.limits) + Math.round(d.pktInPerSec) + W + "/s");
        }
        if (d.tps >= 0) l.add(W + "TPS " + tpsColor(d.tps, d.limits) + f("%.1f", d.tps) + (d.mspt >= 0 ? W + " MSPT " + msptColor(d.mspt, d.limits) + f("%.1f", d.mspt) + W + " ms" : ""));
        if (d.allocMBps >= 0 || d.cpuPct >= 0) {
            l.add((d.allocMBps >= 0 ? W + "Alloc " + allocColor(d.allocMBps, d.limits) + f("%.0f", d.allocMBps) + W + " MB/s " : "")
                    + (d.cpuPct >= 0 ? W + "CPU " + cpuColor(d.cpuPct, d.limits) + f("%.1f%%", d.cpuPct) : ""));
        }
        if (d.sysCpuPct >= 0 || d.sysMemTotal > 0) {
            String ram = ramColor(d.sysRamPct(), d.limits);
            l.add(W + "Sys " + (d.sysCpuPct >= 0 ? W + "CPU " + sysCpuColor(d.sysCpuPct, d.limits) + f("%.0f%%", d.sysCpuPct) + " " : "")
                    + (d.sysMemTotal > 0 && d.sysMemUsed >= 0 ? W + "RAM " + ram + f("%.1f", d.sysMemUsed / GIB) + W + "/" + N + f("%.1f", d.sysMemTotal / GIB) + W + " GB" : ""));
        }
        if (d.heapUsed >= 0 && d.heapMax > 0) {
            String heap = d.heapAfterGcPct < 0 ? N : heapColor(d.heapAfterGcPct, d.limits);
            l.add(W + "Heap " + heap + (d.heapUsed >> 20) + W + "/" + N + (d.heapMax >> 20) + W + " MB GC "
                    + (d.gcAgoSec < 0 ? N + "-" : N + f("%.0f", d.gcAgoSec) + W + "s ago"));
        }
        l.add(W + "Fly " + N + f("%.1f", d.speedBps) + W + " b/s");
        String warn = (d.sndbufCapped ? "sndbuf " : "") + (d.rwndCapped == 1 ? "rwnd" : "");
        if (!warn.isEmpty()) l.add(RED + "⚠ cap: " + warn.trim());
        // 15 lines max: what's wrong always stays; drop the least important values to make room
        String[] drop = {"Hdr", "Buf", "Sys", "Heap", "MSS", "Real", "Packets", "Queue"};
        for (int i = 0; l.size() > 15 && i < drop.length; i++) {
            for (int j = 0; j < l.size(); j++) if (l.get(j).startsWith(W + drop[i])) { l.remove(j); break; }
        }
        while (l.size() > 15) l.remove(l.size() - 1);
        return l;
    }

    /** Sidebar title = the verdict; what's wrong goes on the lines right under it. */
    public static String sidebarTitle(Data d) {
        if (!d.open) return RED + "✘ Something is very wrong";
        if (!d.warned.isEmpty()) return YELLOW + "✔ Something is wrong";
        return GREEN + "✔ Everything is alright";
    }

    /** Width of a sidebar line that fits on every version (1.8 - 1.12 cap lines at 32 characters). */
    static final int SIDEBAR_WIDTH = 30;

    /**
     * What's wrong, for the lines under the title: red checks first, then yellow ones, each in its
     * own colour, comma separated and wrapped onto as many lines as needed.
     */
    static java.util.List<String> problemLines(Data d) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        java.util.List<String> names = new java.util.ArrayList<String>();
        java.util.List<String> colors = new java.util.ArrayList<String>();
        if (!d.open && d.failed.isEmpty()) { names.add("recovering"); colors.add(RED); }
        for (String n : d.failed) { names.add(n); colors.add(RED); }
        for (String n : d.warned) { names.add(n); colors.add(YELLOW); }
        StringBuilder line = new StringBuilder();
        int width = 0;
        for (int i = 0; i < names.size(); i++) {
            String piece = names.get(i) + (i < names.size() - 1 ? "," : "");
            int need = (width == 0 ? 0 : 1) + piece.length();
            if (width > 0 && width + need > SIDEBAR_WIDTH) {
                out.add(line.toString());
                line.setLength(0);
                width = 0;
                need = piece.length();
            }
            if (width > 0) line.append(' ');
            line.append(colors.get(i)).append(names.get(i));
            if (i < names.size() - 1) line.append(SIDE_LABEL).append(',');
            width += need;
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** "1.1 MB" with the number in the value colour and the unit in the label colour. */
    private static String sizeColored(String num, String unit, long bytes) {
        String s = size(bytes);
        int sp = s.lastIndexOf(' ');
        return sp < 0 ? num + s : num + s.substring(0, sp) + unit + s.substring(sp);
    }

    private static String rateColored(String num, String unit, long bytesPerSec) {
        String s = rate(bytesPerSec);
        int sp = s.lastIndexOf(' ');
        return num + s.substring(0, sp) + unit + s.substring(sp);
    }


    private static String verdict(Data d, boolean withReasons) {
        if (!d.open) return RED + "✘" + (withReasons ? reasons(d, RED) : "");
        if (!d.warned.isEmpty()) return YELLOW + "✔" + (withReasons ? reasons(d, YELLOW) : "");
        return GREEN + "✔";
    }

    /** " (red ones, then yellow ones)", each name in its own colour; empty if there's nothing to list. */
    private static String reasons(Data d, String bracket) {
        StringBuilder b = new StringBuilder();
        for (String n : d.failed) b.append(b.length() == 0 ? "" : bracket + ", ").append(RED).append(n);
        for (String n : d.warned) b.append(b.length() == 0 ? "" : bracket + ", ").append(YELLOW).append(n);
        return b.length() == 0 ? "" : " " + bracket + "(" + b + bracket + ")";
    }

    private static String f(String fmt, Object... a) {
        return String.format(Locale.ROOT, fmt, a);
    }





    /** CWND bytes divided by smoothed RTT, in KiB/s. */
    public static long windowRateKBps(TcpInfo t) {
        double rttSec = Math.max(t.rttUs(), 1) / 1_000_000.0;
        return Math.round(t.cwndBytes() / rttSec / 1024.0);
    }

    /**
     * Header bytes on each TCP segment: IPv4 20 / IPv6 40, TCP 20, plus 12 for the timestamp
     * option when the connection negotiated it (tcpi_options bit 1).
     */
    public static int headerBytes(TcpInfo t, boolean ipv6) {
        return (ipv6 ? 40 : 20) + 20 + (t.timestamps() ? 12 : 0);
    }

    /**
     * Share of each full-size segment on the wire that isn't payload: IP + TCP headers, plus
     * Ethernet framing (14 header + 4 FCS + 8 preamble + 12 gap = 38 B), which loopback doesn't have.
     */
    public static double headerOverheadPct(TcpInfo t, boolean loopback, boolean ipv6) {
        int hdr = headerBytes(t, ipv6);
        int eth = loopback ? 0 : ETHERNET_OVERHEAD;
        return (hdr + eth) * 100.0 / (t.sndMss() + hdr + eth);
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


    private static String join(java.util.List<String> parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) {
            if (b.length() > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
    }

    // ---- Colours: green = good, yellow = OK but could be better, red = bad.
    // Red is exactly the limit that fails the verdict check (✘), from the same config.yml values.

    /** Higher is worse: red above the limit, orange above warnFraction of it. */
    private static String worseUp(double v, double limit, double warnFraction) {
        return v > limit ? RED : v > limit * warnFraction ? YELLOW : GREEN;
    }

    static String rttColor(long us, Verdict.Limits l) { return worseUp(us / 1000.0, l.maxRttMs, 0.5); }
    static String jitterColor(long us, Verdict.Limits l) { return worseUp(us / 1000.0, l.maxJitterMs, 0.5); }
    static String queueColor(long us, Verdict.Limits l) { return worseUp(us / 1000.0, l.maxQueueMs, 0.5); }
    static String unsentColor(long bytes, Verdict.Limits l) { return worseUp(bytes / 1024.0, l.maxUnsentKb, 0.25); }
    static String msptColor(double mspt, Verdict.Limits l) { return worseUp(mspt, l.maxMspt, 0.8); }
    static String cpuColor(double pct, Verdict.Limits l) { return worseUp(pct, l.maxCpu, 2.0 / 3.0); }

    static String retxColor(double perSec, Verdict.Limits l) {
        return perSec > l.maxRetxPerSec ? RED : perSec > 0 ? YELLOW : GREEN;
    }

    /** Whole machine: yellow above ~70%, red past the limit. */
    static String sysCpuColor(double pct, Verdict.Limits l) { return worseUp(pct, l.maxSysCpu, 0.78); }
    /** Machine RAM used (cache counts as free): yellow above ~80%, red past the limit. */
    static String ramColor(double pct, Verdict.Limits l) { return worseUp(pct, l.maxSysRam, 0.89); }
    /** Heap left after the last GC (live data): yellow above ~70%, red past the limit. */
    static String heapColor(double pct, Verdict.Limits l) { return worseUp(pct, l.maxHeapAfterGc, 0.82); }
    /** Allocation rate: yellow above a third of the limit (~1000 MB/s), red past it. */
    static String allocColor(double mbps, Verdict.Limits l) { return worseUp(mbps, l.maxAllocMBps, 1.0 / 3.0); }
    /** Minecraft packets per second: yellow above ~1500/s, red past the limit. */
    static String packetsColor(double perSec, Verdict.Limits l) { return worseUp(perSec, l.maxPacketsPerSec, 0.375); }

    /** Lower is worse: red under the minimum, orange under 19.5 (a full 20 is the goal). */
    static String tpsColor(double tps, Verdict.Limits l) {
        return tps < l.minTps ? RED : tps < 19.5 ? YELLOW : GREEN;
    }

    /** BBR green; cubic, reno, ... yellow (could be better), or red if config says non-bbr: fail. */
    static String ccColor(TcpInfo t, Verdict.Limits l) {
        if (CongestionControl.isBbr(t.congestion())) return GREEN;
        return l.nonBbrFails ? RED : YELLOW;
    }

    /** Open green; Disorder/CWR yellow (brief, recovering by itself); Recovery/Loss red. */
    static String stateColor(int caState) {
        return caState == 0 ? GREEN : caState < 3 ? YELLOW : RED;
    }
}
