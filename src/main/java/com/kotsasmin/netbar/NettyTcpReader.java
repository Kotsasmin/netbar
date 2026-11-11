package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import io.netty.channel.epoll.EpollSocketChannel;
import io.netty.channel.epoll.EpollTcpInfo;

/**
 * Fallback when JNA is unavailable: Netty's epoll transport exposes the older part of tcp_info.
 * It lacks delivery_rate and sndbuf_limited, so those come back as -1.
 */
final class NettyTcpReader {
    static TcpInfo read(Channel ch) {
        if (!(ch instanceof EpollSocketChannel ep)) return null;
        EpollTcpInfo t = ep.tcpInfo();
        return new TcpInfo(
                t.caState(), t.rtt(), t.rttvar(),
                t.sndMss(), t.rcvMss(), t.advmss(),
                t.unacked(), t.lost(), t.sndCwnd(), t.pmtu(), t.totalRetrans(),
                -1, -1, -1,
                ep.config().getSendBufferSize(), ep.config().getReceiveBufferSize(),
                CongestionControl.systemDefault(),
                TcpInfo.Source.NETTY_BASIC);
    }
}
