package com.kotsasmin.netbar;

/**
 * Snapshot of one socket's kernel TCP state (Linux struct tcp_info) plus its buffer sizes.
 *
 * Times are microseconds, sizes and rates are bytes (bytes/s), cwnd is in segments, exactly as
 * the kernel reports them. Fields the running kernel or reader cannot supply are -1.
 */
public final class TcpInfo {
    public enum Source { KERNEL_FULL, NETTY_BASIC }

    private final int caState; // tcpi_ca_state: 0 Open, 1 Disorder, 2 CWR, 3 Recovery, 4 Loss
    private final int options; // tcpi_options: 1 timestamps, 2 SACK, 4 window scale, 8 ECN
    private final long rttUs; // tcpi_rtt: smoothed RTT
    private final long rttVarUs; // tcpi_rttvar
    private final long minRttUs; // tcpi_min_rtt: windowed minimum RTT (path delay without queueing)
    private final long sndMss; // tcpi_snd_mss
    private final long rcvMss; // tcpi_rcv_mss
    private final long advMss; // tcpi_advmss
    private final long unacked; // tcpi_unacked: segments in flight
    private final long lost; // tcpi_lost: segments currently considered lost
    private final long retrans; // tcpi_retrans: segments currently being retransmitted
    private final long sndCwnd; // tcpi_snd_cwnd (segments)
    private final long pmtu; // tcpi_pmtu: path MTU
    private final long totalRetrans; // tcpi_total_retrans (cumulative segments)
    private final long notsentBytes; // tcpi_notsent_bytes: queued in the socket, not yet sent
    private final long bytesAcked; // tcpi_bytes_acked (cumulative)
    private final long bytesReceived; // tcpi_bytes_received (cumulative)
    private final long deliveryRate; // tcpi_delivery_rate (bytes/s)
    private final long pacingRate; // tcpi_pacing_rate (bytes/s)
    private final long sndbufLimitedUs; // tcpi_sndbuf_limited (cumulative us)
    private final long rwndLimitedUs; // tcpi_rwnd_limited (cumulative us)
    private final long sndBuf; // SO_SNDBUF as the kernel reports it
    private final long rcvBuf; // SO_RCVBUF as the kernel reports it
    private final String congestion; // TCP_CONGESTION of this socket, e.g. "bbr", "cubic"; null if unknown
    private final Source source;

    public TcpInfo(int caState, int options, long rttUs, long rttVarUs, long minRttUs, long sndMss, long rcvMss, long advMss, long unacked, long lost, long retrans, long sndCwnd, long pmtu, long totalRetrans, long notsentBytes, long bytesAcked, long bytesReceived, long deliveryRate, long pacingRate, long sndbufLimitedUs, long rwndLimitedUs, long sndBuf, long rcvBuf, String congestion, Source source) {
        this.caState = caState;
        this.options = options;
        this.rttUs = rttUs;
        this.rttVarUs = rttVarUs;
        this.minRttUs = minRttUs;
        this.sndMss = sndMss;
        this.rcvMss = rcvMss;
        this.advMss = advMss;
        this.unacked = unacked;
        this.lost = lost;
        this.retrans = retrans;
        this.sndCwnd = sndCwnd;
        this.pmtu = pmtu;
        this.totalRetrans = totalRetrans;
        this.notsentBytes = notsentBytes;
        this.bytesAcked = bytesAcked;
        this.bytesReceived = bytesReceived;
        this.deliveryRate = deliveryRate;
        this.pacingRate = pacingRate;
        this.sndbufLimitedUs = sndbufLimitedUs;
        this.rwndLimitedUs = rwndLimitedUs;
        this.sndBuf = sndBuf;
        this.rcvBuf = rcvBuf;
        this.congestion = congestion;
        this.source = source;
    }

    public int caState() { return caState; }
    public int options() { return options; }
    public boolean timestamps() { return (options & 1) != 0; }
    public long rttUs() { return rttUs; }
    public long rttVarUs() { return rttVarUs; }
    public long minRttUs() { return minRttUs; }
    public long sndMss() { return sndMss; }
    public long rcvMss() { return rcvMss; }
    public long advMss() { return advMss; }
    public long unacked() { return unacked; }
    public long lost() { return lost; }
    public long retrans() { return retrans; }
    public long sndCwnd() { return sndCwnd; }
    public long pmtu() { return pmtu; }
    public long totalRetrans() { return totalRetrans; }
    public long notsentBytes() { return notsentBytes; }
    public long bytesAcked() { return bytesAcked; }
    public long bytesReceived() { return bytesReceived; }
    public long deliveryRate() { return deliveryRate; }
    public long pacingRate() { return pacingRate; }
    public long sndbufLimitedUs() { return sndbufLimitedUs; }
    public long rwndLimitedUs() { return rwndLimitedUs; }
    public long sndBuf() { return sndBuf; }
    public long rcvBuf() { return rcvBuf; }
    public String congestion() { return congestion; }
    public Source source() { return source; }

    public long cwndBytes() {
        return sndCwnd * sndMss;
    }

    /** Extra delay from queues along the path: smoothed RTT minus the lowest RTT seen. -1 if unknown. */
    public long queueDelayUs() {
        return minRttUs < 0 ? -1 : Math.max(0, rttUs - minRttUs);
    }

    public static String caStateName(int s) {
        switch (s) {
            case 0: return "Open";
            case 1: return "Disorder";
            case 2: return "CWR";
            case 3: return "Recovery";
            case 4: return "Loss";
            default: return "?";
        }
    }
}
