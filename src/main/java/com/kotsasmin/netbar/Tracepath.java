package com.kotsasmin.netbar;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Per-hop path trace without root, the way Linux tracepath does it: a UDP probe with TTL = n,
 * and the router that drops it reports back over ICMP, which the kernel queues on the socket's
 * error queue (IP_RECVERR). Reading that with recvmsg(MSG_ERRQUEUE) gives the hop's address and
 * the round-trip time. ICMP "port unreachable" from the target means we've arrived.
 *
 * IPv4 only. Struct offsets are for 64-bit Linux (x86_64 / aarch64).
 */
final class Tracepath {
    static final class Hop {
        final int ttl;
        final String address; // null = no reply
        final double ms;
        final boolean reached;

        Hop(int ttl, String address, double ms, boolean reached) {
            this.ttl = ttl;
            this.address = address;
            this.ms = ms;
            this.reached = reached;
        }
    }

    interface LibC extends Library {
        int socket(int domain, int type, int protocol);
        int setsockopt(int fd, int level, int optname, Pointer optval, int optlen);
        long sendto(int fd, Pointer buf, long len, int flags, Pointer addr, int addrlen);
        int poll(Pointer fds, long nfds, int timeoutMs);
        long recvmsg(int fd, Pointer msg, int flags);
        int close(int fd);
    }

    private static final int AF_INET = 2, SOCK_DGRAM = 2, IPPROTO_IP = 0, IP_TTL = 2, IP_RECVERR = 11;
    private static final int MSG_ERRQUEUE = 0x2000, POLLERR = 0x0008;
    private static final int SO_EE_ORIGIN_ICMP = 2, ICMP_DEST_UNREACH = 3, ICMP_TIME_EXCEEDED = 11;
    private static final int BASE_PORT = 33434;

    private static volatile LibC libc;

    /** Null if tracing works here, otherwise why not. */
    static String unsupportedReason() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("linux")) return "needs Linux";
        if (Native.POINTER_SIZE != 8) return "needs a 64-bit JVM";
        try {
            lib();
            return null;
        } catch (Throwable t) {
            return "JNA unavailable: " + t;
        }
    }

    private static LibC lib() {
        LibC l = libc;
        if (l == null) {
            l = (LibC) Native.loadLibrary("c", LibC.class);
            libc = l;
        }
        return l;
    }

    static List<Hop> trace(InetAddress target, int maxHops, int timeoutMs) {
        if (!(target instanceof Inet4Address)) throw new IllegalArgumentException("only IPv4 targets can be traced");
        LibC c = lib();
        byte[] dst = target.getAddress();
        List<Hop> hops = new ArrayList<Hop>();
        for (int ttl = 1; ttl <= maxHops; ttl++) {
            Hop h = probe(c, dst, ttl, timeoutMs);
            hops.add(h);
            if (h.reached) break;
        }
        return hops;
    }

    private static Hop probe(LibC c, byte[] dst, int ttl, int timeoutMs) {
        int fd = c.socket(AF_INET, SOCK_DGRAM, 0);
        if (fd < 0) return new Hop(ttl, null, -1, false);
        try {
            Memory one = new Memory(4);
            one.setInt(0, 1);
            c.setsockopt(fd, IPPROTO_IP, IP_RECVERR, one, 4);
            Memory ttlVal = new Memory(4);
            ttlVal.setInt(0, ttl);
            c.setsockopt(fd, IPPROTO_IP, IP_TTL, ttlVal, 4);

            // struct sockaddr_in { u16 family; u16 port (network order); u8 addr[4]; u8 zero[8]; }
            Memory addr = new Memory(16);
            addr.clear();
            addr.setShort(0, (short) AF_INET);
            int port = BASE_PORT + ttl;
            addr.setByte(2, (byte) (port >> 8));
            addr.setByte(3, (byte) port);
            for (int i = 0; i < 4; i++) addr.setByte(4 + i, dst[i]);

            Memory payload = new Memory(32);
            payload.clear();
            long start = System.nanoTime();
            if (c.sendto(fd, payload, 32, 0, addr, 16) < 0) return new Hop(ttl, null, -1, false);

            // struct pollfd { int fd; short events; short revents; }; errors always wake poll.
            Memory pfd = new Memory(8);
            long deadline = start + timeoutMs * 1_000_000L;
            while (true) {
                long left = (deadline - System.nanoTime()) / 1_000_000L;
                if (left <= 0) return new Hop(ttl, null, -1, false);
                pfd.setInt(0, fd);
                pfd.setShort(4, (short) 0);
                pfd.setShort(6, (short) 0);
                int r = c.poll(pfd, 1, (int) left);
                if (r <= 0) return new Hop(ttl, null, -1, false);
                if ((pfd.getShort(6) & POLLERR) == 0) continue;
                Hop h = readError(c, fd, ttl, start);
                if (h != null) return h;
            }
        } finally {
            c.close(fd);
        }
    }

    private static Hop readError(LibC c, int fd, int ttl, long start) {
        // struct msghdr (64-bit): name@0, namelen@8, iov@16, iovlen@24, control@32, controllen@40, flags@48
        Memory name = new Memory(16);
        Memory data = new Memory(64);
        Memory iov = new Memory(16);
        iov.setPointer(0, data);
        iov.setLong(8, 64);
        Memory control = new Memory(512);
        control.clear();
        Memory msg = new Memory(56);
        msg.clear();
        msg.setPointer(0, name);
        msg.setInt(8, 16);
        msg.setPointer(16, iov);
        msg.setLong(24, 1);
        msg.setPointer(32, control);
        msg.setLong(40, 512);
        if (c.recvmsg(fd, msg, MSG_ERRQUEUE) < 0) return null;
        double ms = (System.nanoTime() - start) / 1e6;

        long controlLen = msg.getLong(40);
        long off = 0;
        // struct cmsghdr (64-bit): len@0 (size_t), level@8, type@12, data@16
        while (off + 16 <= controlLen) {
            long len = control.getLong(off);
            if (len < 16) break;
            int level = control.getInt(off + 8);
            int type = control.getInt(off + 12);
            if (level == IPPROTO_IP && type == IP_RECVERR) {
                long ee = off + 16;
                // struct sock_extended_err { u32 errno; u8 origin, type, code, pad; u32 info, data; } then offender sockaddr_in
                int origin = control.getByte(ee + 4) & 0xff;
                int icmpType = control.getByte(ee + 5) & 0xff;
                long off4 = ee + 16 + 4;
                String from = (control.getByte(off4) & 0xff) + "." + (control.getByte(off4 + 1) & 0xff) + "."
                        + (control.getByte(off4 + 2) & 0xff) + "." + (control.getByte(off4 + 3) & 0xff);
                if (origin == SO_EE_ORIGIN_ICMP && icmpType == ICMP_TIME_EXCEEDED) return new Hop(ttl, from, ms, false);
                if (origin == SO_EE_ORIGIN_ICMP && icmpType == ICMP_DEST_UNREACH) {
                    // Port unreachable (code 3) from the target = arrived. Any other "unreachable"
                    // means nothing further will answer, so the trace stops either way.
                    return new Hop(ttl, from, ms, true);
                }
                return new Hop(ttl, from, ms, false);
            }
            off += (len + 7) & ~7L;
        }
        return null;
    }

}
