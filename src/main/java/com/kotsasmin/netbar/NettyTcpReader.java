package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import io.netty.channel.epoll.EpollSocketChannel;
import io.netty.channel.epoll.EpollTcpInfo;

/**
 * Fallback when JNA is unavailable: Netty's epoll transport exposes the older part of tcp_info.
 * Fields it doesn't have come back as -1 and are hidden on the bar.
 */
final class NettyTcpReader {
    static TcpInfo read(Channel ch) {
        if (!(ch instanceof EpollSocketChannel)) return null;
        EpollSocketChannel ep = (EpollSocketChannel) ch;
        EpollTcpInfo t = ep.tcpInfo();
        return new TcpInfo(
                t.caState(), t.options(), t.rtt(), t.rttvar(), -1,
                t.sndMss(), t.rcvMss(), t.advmss(),
                t.unacked(), t.lost(), t.retrans(), t.sndCwnd(), t.pmtu(), t.totalRetrans(),
                -1, -1, -1, -1, -1, -1, -1,
                ep.config().getSendBufferSize(), ep.config().getReceiveBufferSize(),
                CongestionControl.systemDefault(),
                TcpInfo.Source.NETTY_BASIC);
    }
}
