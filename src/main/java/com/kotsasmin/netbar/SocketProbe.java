package com.kotsasmin.netbar;

import io.netty.channel.Channel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Picks the best available way to read tcp_info for a Netty channel.
 * The socket file descriptor is found by reflection because the API differs between
 * Netty 4.0 (Minecraft 1.8 - 1.11) and 4.1 (1.12+).
 */
final class SocketProbe {
    private final KernelTcpReader kernel;
    private final String kernelError;
    private volatile String lastFailure;

    SocketProbe(Logger log) {
        KernelTcpReader k = null;
        String err = null;
        try {
            k = new KernelTcpReader();
        } catch (Throwable t) {
            err = t.toString();
            log.warning("JNA could not load (" + t + "); falling back to Netty's tcp_info.");
        }
        this.kernel = k;
        this.kernelError = err;
    }

    boolean hasKernelReader() {
        return kernel != null;
    }

    String kernelError() {
        return kernelError;
    }

    /** Why the last read failed, for /netbar status. */
    String lastFailure() {
        return lastFailure;
    }

    /** @return stats, or null if the channel is closed or not a native Linux socket. */
    TcpInfo read(Channel ch) {
        if (ch == null) { lastFailure = "player channel not found"; return null; }
        if (!ch.isOpen()) { lastFailure = "channel closed"; return null; }
        if (kernel != null) {
            int fd = fdOf(ch);
            if (fd >= 0) {
                TcpInfo t = kernel.read(fd);
                if (t != null) { lastFailure = null; return t; }
                lastFailure = "getsockopt(TCP_INFO) failed";
            } else {
                lastFailure = "not a native socket (" + ch.getClass().getSimpleName() + "); enable native transport";
            }
        }
        try {
            TcpInfo t = NettyTcpReader.read(ch);
            if (t != null) lastFailure = null;
            else if (lastFailure == null) lastFailure = "not an epoll socket (" + ch.getClass().getSimpleName() + ")";
            return t;
        } catch (Throwable t) {
            if (lastFailure == null) lastFailure = "Netty has no tcp_info on this version";
            return null;
        }
    }

    /** File descriptor of an epoll/io_uring channel, or -1 (e.g. NIO channels, non-Linux). */
    static int fdOf(Channel ch) {
        try {
            for (Class<?> c = ch.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Method m : c.getDeclaredMethods()) {
                    if (!m.getName().equals("fd") || m.getParameterTypes().length != 0) continue;
                    m.setAccessible(true);
                    return toFd(m.invoke(ch));
                }
                for (Field f : c.getDeclaredFields()) {
                    if (!f.getName().equals("fd") && !f.getName().equals("socket")) continue;
                    f.setAccessible(true);
                    int fd = toFd(f.get(ch));
                    if (fd >= 0) return fd;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static int toFd(Object o) throws Exception {
        if (o == null) return -1;
        if (o instanceof Integer) return (Integer) o;
        Method iv = o.getClass().getMethod("intValue");
        iv.setAccessible(true);
        return (Integer) iv.invoke(o);
    }
}
