package com.kotsasmin.netbar;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The health verdict: ✔ only when every check passes; any failing check turns it into ✘.
 * Checks this server can't measure are skipped, not failed.
 */
final class Verdict {
    static final class Limits {
        double reopenAfterSec = 2.0;
        double maxRttMs = 150, maxJitterMs = 50;
        double maxQueueMs = 100, maxRetxPerSec = 5, maxUnsentKb = 256;
        boolean requireBbr = true;
        double minTps = 18, maxMspt = 50, maxCpu = 90;

        static Limits from(ConfigurationSection c) {
            Limits l = new Limits();
            if (c == null) return l;
            l.reopenAfterSec = c.getDouble("reopen-after-seconds", l.reopenAfterSec);
            l.maxRttMs = c.getDouble("max-rtt-ms", l.maxRttMs);
            l.maxJitterMs = c.getDouble("max-jitter-ms", l.maxJitterMs);
            l.maxQueueMs = c.getDouble("max-queue-delay-ms", l.maxQueueMs);
            l.maxRetxPerSec = c.getDouble("max-retransmits-per-second", l.maxRetxPerSec);
            l.maxUnsentKb = c.getDouble("max-unsent-kb", l.maxUnsentKb);
            l.requireBbr = c.getBoolean("require-bbr", l.requireBbr);
            l.minTps = c.getDouble("min-tps", l.minTps);
            l.maxMspt = c.getDouble("max-mspt", l.maxMspt);
            l.maxCpu = c.getDouble("max-cpu-percent", l.maxCpu);
            return l;
        }
    }

    /** One check: short name for the bar, value and limit for /netbar status. */
    static final class Check {
        final String name;
        final Boolean ok; // null = skipped
        final String detail;

        Check(String name, Boolean ok, String detail) {
            this.name = name;
            this.ok = ok;
            this.detail = detail;
        }
    }

    private Verdict() {}

    static List<Check> evaluate(BarFormatter.Data d, Limits l) {
        TcpInfo t = d.t;
        List<Check> c = new ArrayList<Check>();
        double rtt = t.rttUs() / 1000.0, jit = t.rttVarUs() / 1000.0;

        // Disorder and CWR are brief and normal; Recovery and Loss mean packets are being lost.
        c.add(new Check("state", t.caState() < 3, "TCP state " + TcpInfo.caStateName(t.caState()) + ", fails on Recovery/Loss"));
        c.add(new Check("RTT", rtt <= l.maxRttMs, f("%.1f ms, max %.0f ms", rtt, l.maxRttMs)));
        c.add(new Check("jitter", jit <= l.maxJitterMs, f("±%.1f ms, max %.0f ms", jit, l.maxJitterMs)));
        c.add(t.queueDelayUs() < 0 ? skip("queue", "kernel has no min_rtt")
                : new Check("queue", t.queueDelayUs() / 1000.0 <= l.maxQueueMs, f("+%.1f ms, max %.0f ms", t.queueDelayUs() / 1000.0, l.maxQueueMs)));
        c.add(d.retxPerSec < 0 ? skip("loss", "retransmit rate not available")
                : new Check("loss", d.retxPerSec <= l.maxRetxPerSec, f("%.0f retx/s (%d lost now), max %.0f/s", d.retxPerSec, t.lost(), l.maxRetxPerSec)));
        if (l.requireBbr) {
            c.add(t.congestion() == null ? skip("CC", "congestion control unknown")
                    : new Check("CC", CongestionControl.isBbr(t.congestion()), CongestionControl.label(t.congestion()) + ", needs BBR"));
        }
        c.add(new Check("sndbuf", !d.sndbufCapped, d.sndbufCapped ? "send buffer is limiting" : "send buffer not limiting"));
        c.add(d.rwndCapped < 0 ? skip("rwnd", "kernel has no rwnd_limited")
                : new Check("rwnd", d.rwndCapped == 0, d.rwndCapped == 1 ? "receive window is limiting" : "receive window not limiting"));
        c.add(t.notsentBytes() < 0 ? skip("unsent", "kernel has no notsent_bytes")
                : new Check("unsent", t.notsentBytes() / 1024.0 <= l.maxUnsentKb, f("%.1f KB, max %.0f KB", t.notsentBytes() / 1024.0, l.maxUnsentKb)));
        c.add(d.tps < 0 ? skip("TPS", "no TPS source on this server")
                : new Check("TPS", d.tps >= l.minTps, f("%.1f, min %.1f", d.tps, l.minTps)));
        c.add(d.mspt < 0 ? skip("MSPT", "no MSPT source on this server")
                : new Check("MSPT", d.mspt <= l.maxMspt, f("%.1f ms, max %.0f ms", d.mspt, l.maxMspt)));
        c.add(d.cpuPct < 0 ? skip("CPU", "no CPU source on this JVM")
                : new Check("CPU", d.cpuPct <= l.maxCpu, f("%.1f%%, max %.0f%%", d.cpuPct, l.maxCpu)));
        return c;
    }

    static List<String> failed(List<Check> checks) {
        List<String> out = new ArrayList<String>();
        for (Check c : checks) if (Boolean.FALSE.equals(c.ok)) out.add(c.name);
        return out;
    }

    private static Check skip(String name, String why) {
        return new Check(name, null, "skipped: " + why);
    }

    private static String f(String fmt, Object... a) {
        return String.format(Locale.ROOT, fmt, a);
    }
}
