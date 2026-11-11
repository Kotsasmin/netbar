package com.kotsasmin.netbar;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;

/**
 * Reads the full Linux struct tcp_info with getsockopt(fd, IPPROTO_TCP, TCP_INFO) through JNA.
 * JNA ships inside the Minecraft server jar, so nothing extra is bundled.
 *
 * Offsets follow include/uapi/linux/tcp.h. Newer fields are only read when the kernel returned
 * enough bytes, so older kernels degrade to -1 instead of garbage.
 */
final class KernelTcpReader {
    private static final int IPPROTO_TCP = 6, TCP_INFO = 11, TCP_CONGESTION = 13;
    private static final int SOL_SOCKET = 1, SO_SNDBUF = 7, SO_RCVBUF = 8;

    // struct tcp_info offsets
    private static final int OFF_CA_STATE = 1;
    private static final int OFF_SND_MSS = 16, OFF_RCV_MSS = 20, OFF_UNACKED = 24, OFF_LOST = 32;
    private static final int OFF_PMTU = 60, OFF_RTT = 68, OFF_RTTVAR = 72, OFF_SND_CWND = 80, OFF_ADVMSS = 84;
    private static final int OFF_TOTAL_RETRANS = 100;
    private static final int OFF_DELIVERY_RATE = 160; // u64, kernel 4.9+
    private static final int OFF_RWND_LIMITED = 176;  // u64, kernel 4.10+
    private static final int OFF_SNDBUF_LIMITED = 184;// u64, kernel 4.10+
    private static final int BUF = 512;

    interface LibC extends Library {
        int getsockopt(int fd, int level, int optname, Pointer optval, IntByReference optlen);
    }

    private final LibC libc;
    private final ThreadLocal<Memory> mem = ThreadLocal.withInitial(() -> new Memory(BUF));

    KernelTcpReader() {
        this.libc = Native.load("c", LibC.class);
    }

    TcpInfo read(int fd) {
        Memory m = mem.get();
        m.clear();
        IntByReference len = new IntByReference(BUF);
        if (libc.getsockopt(fd, IPPROTO_TCP, TCP_INFO, m, len) != 0) return null;
        int n = len.getValue();
        if (n < OFF_TOTAL_RETRANS + 4) return null;

        return new TcpInfo(
                m.getByte(OFF_CA_STATE) & 0xff,
                u32(m, OFF_RTT), u32(m, OFF_RTTVAR),
                u32(m, OFF_SND_MSS), u32(m, OFF_RCV_MSS), u32(m, OFF_ADVMSS),
                u32(m, OFF_UNACKED), u32(m, OFF_LOST),
                u32(m, OFF_SND_CWND), u32(m, OFF_PMTU),
                u32(m, OFF_TOTAL_RETRANS),
                n >= OFF_DELIVERY_RATE + 8 ? m.getLong(OFF_DELIVERY_RATE) : -1,
                n >= OFF_SNDBUF_LIMITED + 8 ? m.getLong(OFF_SNDBUF_LIMITED) : -1,
                n >= OFF_RWND_LIMITED + 8 ? m.getLong(OFF_RWND_LIMITED) : -1,
                sockInt(fd, SO_SNDBUF), sockInt(fd, SO_RCVBUF),
                congestion(fd),
                TcpInfo.Source.KERNEL_FULL);
    }

    /** Congestion-control algorithm this socket is actually using (per socket, not the system default). */
    private String congestion(int fd) {
        Memory m = new Memory(16);
        m.clear();
        IntByReference len = new IntByReference(16);
        if (libc.getsockopt(fd, IPPROTO_TCP, TCP_CONGESTION, m, len) != 0) return null;
        String s = m.getString(0, "US-ASCII");
        return s.isEmpty() ? null : s;
    }

    private long sockInt(int fd, int opt) {
        Memory m = new Memory(4);
        IntByReference len = new IntByReference(4);
        return libc.getsockopt(fd, SOL_SOCKET, opt, m, len) == 0 ? (m.getInt(0) & 0xffffffffL) : -1;
    }

    private static long u32(Memory m, int off) {
        return m.getInt(off) & 0xffffffffL;
    }
}
