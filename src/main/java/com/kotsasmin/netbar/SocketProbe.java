package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import io.netty.channel.unix.UnixChannel;

import java.util.logging.Logger;

/** Picks the best available way to read tcp_info for a Netty channel. */
final class SocketProbe {
    private final KernelTcpReader kernel;

    SocketProbe(Logger log) {
        KernelTcpReader k = null;
        try {
            k = new KernelTcpReader();
        } catch (Throwable t) {
            log.warning("JNA not available (" + t + "); using Netty fallback without delivery_rate/sndbuf_limited.");
        }
        this.kernel = k;
    }

    String mode() {
        return kernel != null ? "kernel tcp_info via JNA (full)" : "Netty epoll tcp_info (basic)";
    }

    /** @return stats, or null if the channel is closed or not a native Linux socket. */
    TcpInfo read(Channel ch) {
        if (ch == null || !ch.isOpen()) return null;
        if (kernel != null && ch instanceof UnixChannel uc) {
            int fd = uc.fd().intValue();
            if (fd >= 0) {
                TcpInfo t = kernel.read(fd);
                if (t != null) return t;
            }
        }
        try {
            return NettyTcpReader.read(ch);
        } catch (Throwable t) {
            return null;
        }
    }
}
