package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts Minecraft packets in and out of one connection. Sits right before the server's
 * "packet_handler" (the same name on 1.8 - 26.x), where inbound objects are already decoded
 * packets and outbound ones are not yet encoded, so each count is one game packet.
 */
final class PacketCounter extends ChannelDuplexHandler {
    static final String NAME = "netbar_counter";
    private static final String ANCHOR = "packet_handler";

    final AtomicLong in = new AtomicLong();
    final AtomicLong out = new AtomicLong();

    /** Installs (or finds) the counter on a channel. Returns null if the pipeline has no packet_handler. */
    static PacketCounter attach(Channel ch) {
        if (ch == null || !ch.isOpen()) return null;
        try {
            ChannelHandler existing = ch.pipeline().get(NAME);
            if (existing instanceof PacketCounter) return (PacketCounter) existing;
            if (ch.pipeline().get(ANCHOR) == null) return null;
            PacketCounter c = new PacketCounter();
            ch.pipeline().addBefore(ANCHOR, NAME, c);
            return c;
        } catch (Throwable t) {
            return null;
        }
    }

    static void detach(Channel ch) {
        try {
            if (ch != null && ch.pipeline().get(NAME) != null) ch.pipeline().remove(NAME);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        in.incrementAndGet();
        super.channelRead(ctx, msg);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        out.incrementAndGet();
        super.write(ctx, msg, promise);
    }
}
