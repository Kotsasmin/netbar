package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;

/**
 * Everything the bar shows about one connection, sampled at most once per tick no matter how
 * many admins are watching it.
 */
final class TargetStats {
    /** How long a warning stays up after the kernel last reported the condition. */
    private static final long HOLD_NANOS = 1_000_000_000L;

    private final SpeedTracker speed = new SpeedTracker();
    private final RollingRate retx = new RollingRate();
    private final RollingRate tx = new RollingRate();
    private final RollingRate rx = new RollingRate();
    private final RollingRate pktIn = new RollingRate();
    private final RollingRate pktOut = new RollingRate();
    private long lastSndbuf = -1, lastRwnd = -1;
    private long sndbufAt = Long.MIN_VALUE, rwndAt = Long.MIN_VALUE;
    private long sampledTick = Long.MIN_VALUE;
    private PacketCounter counter;
    private boolean counterTried;

    TcpInfo info;
    boolean loopback;
    boolean ipv6;
    double speedBps;

    private long verdictTick = Long.MIN_VALUE;
    private long lastFailNanos = Long.MIN_VALUE;
    private boolean open = true;
    private java.util.List<Verdict.Check> checks = new java.util.ArrayList<Verdict.Check>();

    /**
     * Applies the verdict for this tick: Closed as soon as any check fails, Open again only after
     * the connection has stayed clean for reopenAfterSec. Idempotent within a tick.
     */
    void applyVerdict(BarFormatter.Data d, Verdict.Limits limits, long tick) {
        if (tick != verdictTick) {
            verdictTick = tick;
            checks = Verdict.evaluate(d, limits);
            long now = System.nanoTime();
            if (!Verdict.failed(checks).isEmpty()) {
                lastFailNanos = now;
                open = false;
            } else {
                open = lastFailNanos == Long.MIN_VALUE || now - lastFailNanos >= (long) (limits.reopenAfterSec * 1e9);
            }
        }
        d.open = open;
        d.failed = Verdict.failed(checks);
        d.warned = Verdict.warned(checks);
    }

    java.util.List<Verdict.Check> checks() { return checks; }
    boolean isOpen() { return open; }
    boolean hasWarnings() { return !Verdict.warned(checks).isEmpty(); }

    void sample(Player p, long tick, SocketProbe probe) {
        if (tick == sampledTick) return;
        sampledTick = tick;
        long now = System.nanoTime();

        Channel ch = ChannelResolver.channelOf(p);
        if (!counterTried || (counter == null && ch != null)) {
            counter = PacketCounter.attach(ch);
            counterTried = true;
        }
        if (ch != null && ch.remoteAddress() instanceof InetSocketAddress) {
            InetSocketAddress a = (InetSocketAddress) ch.remoteAddress();
            loopback = a.getAddress() != null && a.getAddress().isLoopbackAddress();
            ipv6 = a.getAddress() instanceof java.net.Inet6Address;
        }

        info = probe.read(ch);
        speedBps = speed.sample(p, tick);
        if (info == null) return;

        retx.add(now, info.totalRetrans());
        tx.add(now, info.bytesAcked());
        rx.add(now, info.bytesReceived());
        if (counter != null) {
            pktIn.add(now, counter.in.get());
            pktOut.add(now, counter.out.get());
        }

        if (info.sndbufLimitedUs() >= 0) {
            if (lastSndbuf >= 0 && info.sndbufLimitedUs() > lastSndbuf) sndbufAt = now;
            lastSndbuf = info.sndbufLimitedUs();
        }
        if (info.rwndLimitedUs() >= 0) {
            if (lastRwnd >= 0 && info.rwndLimitedUs() > lastRwnd) rwndAt = now;
            lastRwnd = info.rwndLimitedUs();
        }
    }

    /** Kernel held back sending because the send buffer was full, within the last second. */
    boolean sndbufCapped() {
        if (info == null) return false;
        if (info.sndbufLimitedUs() >= 0) return recent(sndbufAt);
        // No kernel counter (Netty fallback): CWND larger than the usable half of SO_SNDBUF.
        return info.sndBuf() > 0 && info.cwndBytes() > info.sndBuf() / 2;
    }

    /** The other side's receive window was the limit, within the last second. -1 = unknown. */
    int rwndCapped() {
        if (info == null || info.rwndLimitedUs() < 0) return -1;
        return recent(rwndAt) ? 1 : 0;
    }

    private static boolean recent(long at) {
        return at != Long.MIN_VALUE && System.nanoTime() - at < HOLD_NANOS;
    }

    double retxPerSec() { return retx.perSecond(); }
    double txBytesPerSec() { return tx.perSecond(); }
    double rxBytesPerSec() { return rx.perSecond(); }
    double pktInPerSec() { return counter == null ? -1 : pktIn.perSecond(); }
    double pktOutPerSec() { return counter == null ? -1 : pktOut.perSecond(); }
    boolean hasPacketCounter() { return counter != null; }

    void close(Player p) {
        if (counter != null) PacketCounter.detach(ChannelResolver.channelOf(p));
        counter = null;
    }
}
