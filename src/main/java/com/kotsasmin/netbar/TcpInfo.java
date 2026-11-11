package com.kotsasmin.netbar;

/**
 * Snapshot of one socket's kernel TCP state (Linux struct tcp_info) plus its buffer sizes.
 *
 * Times are microseconds, sizes are bytes, cwnd is in segments, exactly as the kernel reports them.
 * Fields the running kernel or reader cannot supply are -1.
 */
public record TcpInfo(
        int caState,          // tcpi_ca_state: 0 Open, 1 Disorder, 2 CWR, 3 Recovery, 4 Loss
        long rttUs,           // tcpi_rtt: smoothed RTT
        long rttVarUs,        // tcpi_rttvar
        long sndMss,          // tcpi_snd_mss
        long rcvMss,          // tcpi_rcv_mss
        long advMss,          // tcpi_advmss
        long unacked,         // tcpi_unacked: segments in flight
        long lost,            // tcpi_lost
        long sndCwnd,         // tcpi_snd_cwnd (segments)
        long pmtu,            // tcpi_pmtu
        long totalRetrans,    // tcpi_total_retrans
        long deliveryRate,    // tcpi_delivery_rate (bytes/s), -1 if unavailable
        long sndbufLimitedUs, // tcpi_sndbuf_limited (cumulative us), -1 if unavailable
        long rwndLimitedUs,   // tcpi_rwnd_limited (cumulative us), -1 if unavailable
        long sndBuf,          // SO_SNDBUF as the kernel reports it
        long rcvBuf,          // SO_RCVBUF as the kernel reports it
        String congestion,    // TCP_CONGESTION of this socket, e.g. "bbr", "cubic"; null if unknown
        Source source
) {
    public enum Source { KERNEL_FULL, NETTY_BASIC }

    public long cwndBytes() {
        return sndCwnd * sndMss;
    }

    public static String caStateName(int s) {
        return switch (s) {
            case 0 -> "Open";
            case 1 -> "Disorder";
            case 2 -> "CWR";
            case 3 -> "Recovery";
            case 4 -> "Loss";
            default -> "?";
        };
    }
}
