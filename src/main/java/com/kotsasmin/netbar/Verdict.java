package com.kotsasmin.netbar;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The health verdict, in three levels:
 *   green ✔  every check is good
 *   yellow ✔ nothing is bad, but something is in the middle range ("could be better")
 *   red ✘    something is past its limit ("problem")
 *
 * Each check's level comes from the same function that colours its value on the bar, so a value's
 * colour and the tick always agree. Checks this server can't measure are skipped.
 */
final class Verdict {
    enum Level { OK, WARN, FAIL, SKIP }

    static final class Limits {
        double reopenAfterSec = 2.0;
        double maxRttMs = 150, maxJitterMs = 50;
        double maxQueueMs = 100, maxRetxPerSec = 5, maxUnsentKb = 256;
        /** Non-BBR congestion control (cubic, reno, ...): false = yellow "could be better", true = red problem. */
        boolean nonBbrFails = false;
        double minTps = 18, maxMspt = 50, maxCpu = 90;
        double maxSysCpu = 90, maxSysRam = 90, maxHeapAfterGc = 85, maxAllocMBps = 3000, maxPacketsPerSec = 4000;

        static Limits from(ConfigurationSection c) {
            Limits l = new Limits();
            if (c == null) return l;
            l.reopenAfterSec = c.getDouble("reopen-after-seconds", l.reopenAfterSec);
            l.maxRttMs = c.getDouble("max-rtt-ms", l.maxRttMs);
            l.maxJitterMs = c.getDouble("max-jitter-ms", l.maxJitterMs);
            l.maxQueueMs = c.getDouble("max-queue-delay-ms", l.maxQueueMs);
            l.maxRetxPerSec = c.getDouble("max-retransmits-per-second", l.maxRetxPerSec);
            l.maxUnsentKb = c.getDouble("max-unsent-kb", l.maxUnsentKb);
            l.nonBbrFails = "fail".equalsIgnoreCase(c.getString("non-bbr", "warn"));
            l.minTps = c.getDouble("min-tps", l.minTps);
            l.maxMspt = c.getDouble("max-mspt", l.maxMspt);
            l.maxCpu = c.getDouble("max-cpu-percent", l.maxCpu);
            l.maxSysCpu = c.getDouble("max-system-cpu-percent", l.maxSysCpu);
            l.maxSysRam = c.getDouble("max-system-ram-percent", l.maxSysRam);
            l.maxHeapAfterGc = c.getDouble("max-heap-after-gc-percent", l.maxHeapAfterGc);
            l.maxAllocMBps = c.getDouble("max-alloc-mb-per-second", l.maxAllocMBps);
            l.maxPacketsPerSec = c.getDouble("max-packets-per-second", l.maxPacketsPerSec);
            return l;
        }
    }

    /** One check: short name for the bar, level, and value/limit for /netbar status. */
    static final class Check {
        final String name;
        final Level level;
        final String detail;

        Check(String name, Level level, String detail) {
            this.name = name;
            this.level = level;
            this.detail = detail;
        }
    }

    private Verdict() {}

    /** Turns a value colour (§a green / §e yellow / §c red) into the check level. */
    static Level fromColor(String color) {
        if ("§c".equals(color)) return Level.FAIL;
        if ("§e".equals(color)) return Level.WARN;
        return Level.OK;
    }

    static List<Check> evaluate(BarFormatter.Data d, Limits l) {
        TcpInfo t = d.t;
        List<Check> c = new ArrayList<Check>();
        double rtt = t.rttUs() / 1000.0, jit = t.rttVarUs() / 1000.0;

        c.add(new Check("state", fromColor(BarFormatter.stateColor(t.caState())),
                "TCP state " + TcpInfo.caStateName(t.caState()) + " (Disorder/CWR = could be better, Recovery/Loss = problem)"));
        c.add(new Check("RTT", fromColor(BarFormatter.rttColor(t.rttUs(), l)), f("%.1f ms, max %.0f ms", rtt, l.maxRttMs)));
        c.add(new Check("jitter", fromColor(BarFormatter.jitterColor(t.rttVarUs(), l)), f("±%.1f ms, max %.0f ms", jit, l.maxJitterMs)));
        c.add(t.queueDelayUs() < 0 ? skip("queue", "kernel has no min_rtt")
                : new Check("queue", fromColor(BarFormatter.queueColor(t.queueDelayUs(), l)), f("+%.1f ms, max %.0f ms", t.queueDelayUs() / 1000.0, l.maxQueueMs)));
        if (d.retxPerSec < 0) {
            c.add(skip("loss", "retransmit rate not available"));
        } else {
            Level lv = fromColor(BarFormatter.retxColor(d.retxPerSec, l));
            if (lv == Level.OK && t.lost() > 0) lv = Level.WARN;
            c.add(new Check("loss", lv, f("%.0f retx/s (%d lost now), max %.0f/s", d.retxPerSec, t.lost(), l.maxRetxPerSec)));
        }
        c.add(t.congestion() == null ? skip("CC", "congestion control unknown")
                : new Check("CC", fromColor(BarFormatter.ccColor(t, l)), CongestionControl.label(t.congestion())
                + (l.nonBbrFails ? ", BBR required" : ", BBR recommended")));
        c.add(new Check("sndbuf", d.sndbufCapped ? Level.FAIL : Level.OK, d.sndbufCapped ? "send buffer is limiting" : "send buffer not limiting"));
        c.add(d.rwndCapped < 0 ? skip("rwnd", "kernel has no rwnd_limited")
                : new Check("rwnd", d.rwndCapped == 1 ? Level.FAIL : Level.OK, d.rwndCapped == 1 ? "receive window is limiting" : "receive window not limiting"));
        c.add(t.notsentBytes() < 0 ? skip("unsent", "kernel has no notsent_bytes")
                : new Check("unsent", fromColor(BarFormatter.unsentColor(t.notsentBytes(), l)), f("%.1f KB, max %.0f KB", t.notsentBytes() / 1024.0, l.maxUnsentKb)));
        c.add(d.tps < 0 ? skip("TPS", "no TPS source on this server")
                : new Check("TPS", fromColor(BarFormatter.tpsColor(d.tps, l)), f("%.1f, min %.1f", d.tps, l.minTps)));
        c.add(d.mspt < 0 ? skip("MSPT", "no MSPT source on this server")
                : new Check("MSPT", fromColor(BarFormatter.msptColor(d.mspt, l)), f("%.1f ms, max %.0f ms", d.mspt, l.maxMspt)));
        c.add(d.cpuPct < 0 ? skip("CPU", "no CPU source on this JVM")
                : new Check("CPU", fromColor(BarFormatter.cpuColor(d.cpuPct, l)), f("%.1f%%, max %.0f%%", d.cpuPct, l.maxCpu)));
        c.add(d.sysCpuPct < 0 ? skip("sysCPU", "no /proc/stat")
                : new Check("sysCPU", fromColor(BarFormatter.sysCpuColor(d.sysCpuPct, l)), f("machine %.0f%%, max %.0f%%", d.sysCpuPct, l.maxSysCpu)));
        c.add(d.sysRamPct() < 0 ? skip("RAM", "no /proc/meminfo")
                : new Check("RAM", fromColor(BarFormatter.ramColor(d.sysRamPct(), l)), f("machine %.0f%% used, max %.0f%%", d.sysRamPct(), l.maxSysRam)));
        c.add(d.heapAfterGcPct < 0 ? skip("heap", "waiting for the first GC")
                : new Check("heap", fromColor(BarFormatter.heapColor(d.heapAfterGcPct, l)), f("%.0f%% left after last GC, max %.0f%%", d.heapAfterGcPct, l.maxHeapAfterGc)));
        c.add(d.allocMBps < 0 ? skip("alloc", "allocation rate not available")
                : new Check("alloc", fromColor(BarFormatter.allocColor(d.allocMBps, l)), f("%.0f MB/s, max %.0f MB/s", d.allocMBps, l.maxAllocMBps)));
        double pkt = Math.max(d.pktInPerSec, d.pktOutPerSec);
        c.add(d.pktInPerSec < 0 || d.pktOutPerSec < 0 ? skip("packets", "no packet counter")
                : new Check("packets", fromColor(BarFormatter.packetsColor(pkt, l)), f("%.0f/s busiest direction, max %.0f/s", pkt, l.maxPacketsPerSec)));
        return c;
    }

    /** Names of checks at exactly this level. */
    static List<String> named(List<Check> checks, Level level) {
        List<String> out = new ArrayList<String>();
        for (Check c : checks) if (c.level == level) out.add(c.name);
        return out;
    }

    static List<String> failed(List<Check> checks) {
        return named(checks, Level.FAIL);
    }

    static List<String> warned(List<Check> checks) {
        return named(checks, Level.WARN);
    }

    private static Check skip(String name, String why) {
        return new Check(name, Level.SKIP, "skipped: " + why);
    }

    private static String f(String fmt, Object... a) {
        return String.format(Locale.ROOT, fmt, a);
    }
}
