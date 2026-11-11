package com.kotsasmin.netbar;

import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.epoll.EpollEventLoopGroup;
import io.netty.channel.epoll.EpollServerSocketChannel;
import io.netty.channel.epoll.EpollSocketChannel;
import io.netty.channel.epoll.EpollTcpInfo;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Opens a real epoll loopback connection and checks the JNA reader against Netty's own tcp_info. */
class ReaderTest {

    @Test
    void kernelReaderMatchesNettyOnLoopback() throws Exception {
        EventLoopGroup g = new EpollEventLoopGroup(1);
        try {
            Channel server = new ServerBootstrap().group(g).channel(EpollServerSocketChannel.class)
                    .childHandler(new ChannelInboundHandlerAdapter()).bind(new InetSocketAddress("127.0.0.1", 0)).sync().channel();
            EpollSocketChannel client = (EpollSocketChannel) new Bootstrap().group(g).channel(EpollSocketChannel.class)
                    .handler(new ChannelInboundHandlerAdapter()).connect(server.localAddress()).sync().channel();
            // push some data so cwnd/rtt have real samples
            for (int i = 0; i < 199; i++) client.write(Unpooled.wrappedBuffer(new byte[16384]));
            client.writeAndFlush(Unpooled.wrappedBuffer(new byte[16384])).sync();
            Thread.sleep(200);

            TcpInfo k = new SocketProbe(Logger.getLogger("t")).read(client);
            EpollTcpInfo n = client.tcpInfo();
            assertNotNull(k);
            assertEquals(TcpInfo.Source.KERNEL_FULL, k.source());
            assertEquals(n.sndMss(), k.sndMss());
            assertEquals(n.advmss(), k.advMss());
            assertEquals(n.sndCwnd(), k.sndCwnd());
            assertEquals(n.caState(), k.caState());
            assertEquals(client.config().getSendBufferSize(), k.sndBuf());
            assertTrue(k.sndMss() > 1460, "loopback should be 'jumbo' (big MTU), got " + k.sndMss());
            assertNotNull(k.congestion());
            assertTrue(k.deliveryRate() >= 0, "delivery_rate should be present on this kernel");
            assertTrue(k.sndbufLimitedUs() >= 0);

            String bar = PlainTextComponentSerializer.plainText().serialize(BarFormatter.format(k, false, 12.3, 4.5, 4.3));
            System.out.println("BAR: " + bar);
            System.out.println("CC raw=" + k.congestion() + " label=" + CongestionControl.label(k.congestion()));
            assertTrue(bar.startsWith("RTT "));
            assertTrue(bar.contains("MSS jumbo (" + k.sndMss() + "/"));
            client.close().sync();
            server.close().sync();
        } finally {
            g.shutdownGracefully().sync();
        }
    }

    @Test
    void streamValuesReproduce() {
        // OECi6AnUN5g frame: CWND 13.0 MB, RTT 96.3 ms -> stream shows ~138472 KB/s
        long mss = 8948, cwnd = Math.round(13.0 * 1024 * 1024 / mss);
        TcpInfo t = new TcpInfo(0, 96_300, 3_600, mss, 8948, 8948, 2, 0, cwnd, 9000, 0, -1, -1, -1,
                8L << 20, 8L << 20, "bbr", TcpInfo.Source.KERNEL_FULL);
        long kb = BarFormatter.windowRateKBps(t);
        assertTrue(Math.abs(kb - 138472) < 138472 * 0.01, "got " + kb);
        String bar = PlainTextComponentSerializer.plainText().serialize(BarFormatter.format(t, true, 565.8, 7.6, 2.0));
        System.out.println("BAR: " + bar);
        assertTrue(bar.contains("MSS jumbo (8948/8948 adv:8948)"));
        assertTrue(bar.contains("CWND 13.0 MB"));
        assertTrue(bar.contains("Buf S:8.0 MB R:8.0 MB"));
        assertTrue(bar.contains("| Open |"));
        assertTrue(bar.contains("⚠ sndbuf cap | fly:2.0"));
    }
}
