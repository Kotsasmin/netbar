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
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ReaderTest {

    private static String plain(String s) {
        return s.replaceAll("§.", "");
    }

    /** Opens a real epoll loopback connection and checks the JNA reader against Netty's own tcp_info. */
    @Test
    void kernelReaderMatchesNettyOnLoopback() throws Exception {
        EventLoopGroup g = new EpollEventLoopGroup(1);
        try {
            Channel server = new ServerBootstrap().group(g).channel(EpollServerSocketChannel.class)
                    .childHandler(new ChannelInboundHandlerAdapter()).bind(new InetSocketAddress("127.0.0.1", 0)).sync().channel();
            EpollSocketChannel client = (EpollSocketChannel) new Bootstrap().group(g).channel(EpollSocketChannel.class)
                    .handler(new ChannelInboundHandlerAdapter()).connect(server.localAddress()).sync().channel();
            for (int i = 0; i < 199; i++) client.write(Unpooled.wrappedBuffer(new byte[16384]));
            client.writeAndFlush(Unpooled.wrappedBuffer(new byte[16384])).sync();
            Thread.sleep(200);

            assertTrue(SocketProbe.fdOf(client) >= 0, "fd found by reflection");
            TcpInfo k = new SocketProbe(Logger.getLogger("t")).read(client);
            EpollTcpInfo n = client.tcpInfo();
            assertNotNull(k);
            assertEquals(TcpInfo.Source.KERNEL_FULL, k.source());
            assertEquals(n.sndMss(), k.sndMss());
            assertEquals(n.advmss(), k.advMss());
            assertEquals(n.sndCwnd(), k.sndCwnd());
            assertEquals(n.caState(), k.caState());
            assertEquals(n.pmtu(), k.pmtu());
            assertEquals(n.totalRetrans(), k.totalRetrans());
            assertEquals(client.config().getSendBufferSize(), k.sndBuf());
            assertTrue(k.sndMss() > 1460, "loopback should be 'jumbo', got " + k.sndMss());
            assertNotNull(k.congestion());
            assertTrue(k.minRttUs() >= 0 && k.minRttUs() <= k.rttUs() + 1000, "min_rtt " + k.minRttUs());
            assertTrue(k.bytesAcked() >= 199 * 16384L, "bytes_acked " + k.bytesAcked());
            assertTrue(k.notsentBytes() >= 0);
            assertTrue(k.sndbufLimitedUs() >= 0);

            BarFormatter.Data d = new BarFormatter.Data();
            d.t = k;
            d.loopback = true;
            d.retxPerSec = 0; d.txBps = 2048; d.rxBps = 1024; d.pktInPerSec = 20; d.pktOutPerSec = 40;
            d.tps = 20; d.mspt = 1.2; d.allocMBps = 12.3; d.cpuPct = 4.5; d.speedBps = 4.3;
            d.heapUsed = 812L << 20; d.heapMax = 2048L << 20; d.gcAgoSec = 3;
            d.sysCpuPct = 23; d.sysMemUsed = 12L << 30; d.sysMemTotal = 31L << 30;
            for (BarFormatter.Mode m : BarFormatter.Mode.values()) {
                System.out.println("BAR " + m + ": " + plain(BarFormatter.format(m, d)));
            }
            List<String> side = new java.util.ArrayList<String>();
            for (String line : BarFormatter.sidebarLines(d)) side.add(plain(line));
            System.out.println("SIDEBAR: " + side);
            assertEquals(0, k.timestamps() ? 0 : 1, "loopback negotiates TCP timestamps");
            String all = String.join("\n", side);
            assertTrue(all.contains("Queue +"));
            assertTrue(all.contains("Hdr 0.08% 52B"), all); // 52 B of headers on a 65483 B loopback segment
            assertTrue(all.contains("Fly 4.3 b/s"));
            assertTrue(all.contains("CPU 4.5%"));
            assertTrue(all.contains("Heap 812/2048 MB GC 3s ago"), all);
            assertTrue(all.contains("Sys CPU 23% RAM 12.0/31.0 GB"), all);
            assertTrue(all.contains("Retx 0/s lost 0 unsent 0.0 KB"), all);
            assertTrue(all.contains("Real ↑2.0 ↓1.0 KB/s"));
            assertTrue(all.contains("Packets ↑40 ↓20/s"));
            assertTrue(all.contains("TPS 20.0 MSPT 1.2"));
            assertTrue(side.size() <= 15);
            assertEquals("✔ Everything is alright", plain(BarFormatter.sidebarTitle(d)));
            assertTrue(side.get(0).startsWith("RTT"), "nothing wrong: no problem lines");
            // labels and units are white, and no white text holds a number: all data is coloured
            for (String line : BarFormatter.sidebarLines(d)) {
                for (String run : line.split("(?=§)")) {
                    if (run.startsWith("§f")) assertFalse(run.substring(2).matches(".*\\d.*"), "white data in: " + line);
                }
            }
            assertTrue(plain(BarFormatter.format(BarFormatter.Mode.CLASSIC, d)).contains("| MSPT 1.2ms"));
            for (String line : side) assertTrue(line.length() <= 32, "sidebar line too long for 1.8: " + line);
            client.close().sync();
            server.close().sync();
        } finally {
            g.shutdownGracefully().sync();
        }
    }

    /** Values from a stream frame (OECi6AnUN5g) reproduce the stream's classic bar. */
    @Test
    void streamValuesReproduce() {
        long mss = 8948, cwnd = Math.round(13.0 * 1024 * 1024 / mss);
        TcpInfo t = new TcpInfo(0, 1, 96_300, 3_600, 90_000, mss, 8948, 8948, 2, 0, 0, cwnd, 9000, 0,
                0, 0, 0, -1, -1, 0, 0, 8L << 20, 8L << 20, "bbr", TcpInfo.Source.KERNEL_FULL);
        assertEquals(138472, BarFormatter.windowRateKBps(t), 138472 * 0.01);
        BarFormatter.Data d = new BarFormatter.Data();
        d.t = t; d.sndbufCapped = true; d.allocMBps = 565.8; d.cpuPct = 7.6; d.speedBps = 2.0;
        String bar = plain(BarFormatter.format(BarFormatter.Mode.CLASSIC, d));
        System.out.println("BAR: " + bar);
        assertTrue(bar.startsWith("RTT 96.3±3.6ms | MSS jumbo (8948/8948 adv:8948) | CC bbr"));
        assertTrue(bar.contains("CWND 13.0 MB | Buf S:8.0 MB R:8.0 MB | ✔ | ~1381"));
        assertTrue(bar.endsWith("Alloc 565.8 MB/s | CPU 7.6% | ⚠ sndbuf cap | fly:2.0"));
        // classic leaves out the additions
        assertFalse(bar.contains("q ") || bar.contains("retx") || bar.contains("TPS"));
    }

    /** Fields the server can't provide are left off instead of showing junk. */
    @Test
    void missingFieldsAreSkipped() {
        TcpInfo t = new TcpInfo(3, 1, 50_000, 2_000, -1, 1448, 1448, 1448, 0, 2, 1, 10, 1500, 5,
                -1, -1, -1, -1, -1, -1, -1, 87380, 87380, "cubic", TcpInfo.Source.NETTY_BASIC);
        BarFormatter.Data d = new BarFormatter.Data();
        d.t = t; d.retxPerSec = 3;
        List<Verdict.Check> checks = Verdict.evaluate(d, new Verdict.Limits());
        d.open = false;
        d.failed = Verdict.failed(checks);
        d.warned = Verdict.warned(checks);
        String full = plain(BarFormatter.format(BarFormatter.Mode.FULL, d));
        System.out.println("BAR missing: " + full);
        assertFalse(full.contains("Alloc"));
        String side = String.join("\n", BarFormatter.sidebarLines(d)).replaceAll("§.", "");
        assertFalse(side.contains("Queue"));
        assertFalse(side.contains("Real"));
        assertFalse(side.contains("Unsent"));
        assertFalse(side.contains("TPS"));
        assertTrue(full.contains("✘ (state, loss, CC)"), full);
        assertEquals(java.util.Arrays.asList("loss", "CC"), d.warned); // 3 retx/s and cubic: could be better
        // TPS, MSPT, CPU, queue, unsent and rwnd can't be measured here: skipped, not failed
        long skipped = checks.stream().filter(c -> c.level == Verdict.Level.SKIP).count();
        assertEquals(11, skipped); // + sysCPU, RAM, heap, alloc, packets: not set in this test
        assertTrue(side.contains("Retx 3/s lost 2"));
        assertFalse(side.contains("unsent"));
        assertEquals("✘ Something is very wrong", plain(BarFormatter.sidebarTitle(d)));
        java.util.List<String> lines = BarFormatter.sidebarLines(d);
        assertEquals("state, loss, CC", plain(lines.get(0)), "what's wrong, right under the title");
        assertTrue(lines.get(0).startsWith("§cstate"), "red first");
        assertTrue(lines.get(0).contains("§eloss"), "then yellow");
        d.open = true;
        d.failed = new java.util.ArrayList<String>();
        assertEquals("✔ Something is wrong", plain(BarFormatter.sidebarTitle(d)));
        assertEquals("loss, CC", plain(BarFormatter.sidebarLines(d).get(0)));
        assertTrue(BarFormatter.sidebarTitle(d).startsWith("§e✔"));
        assertTrue(BarFormatter.format(BarFormatter.Mode.CLASSIC, d).contains("§e✔"));
        // a long list wraps onto more lines instead of running off the edge
        d.open = false;
        d.failed = java.util.Arrays.asList("state", "RTT", "jitter", "queue", "loss", "sndbuf", "rwnd");
        d.warned = java.util.Arrays.asList("CC", "TPS", "MSPT", "CPU");
        java.util.List<String> wrapped = BarFormatter.problemLines(d);
        assertTrue(wrapped.size() >= 2, wrapped.toString());
        StringBuilder joined = new StringBuilder();
        for (String w : wrapped) {
            assertTrue(plain(w).length() <= BarFormatter.SIDEBAR_WIDTH, "too wide: " + plain(w));
            joined.append(plain(w)).append(' ');
        }
        assertEquals("state, RTT, jitter, queue, loss, sndbuf, rwnd, CC, TPS, MSPT, CPU", joined.toString().trim());
        assertTrue(BarFormatter.sidebarLines(d).size() <= 15);
        assertEquals("✘ Something is very wrong", plain(BarFormatter.sidebarTitle(d)));
    }

    /** IPv4/TCP with timestamps over Ethernet: (1500-1448+38)/(1500+38) = 5.9%. */
    @Test
    void headerOverhead() {
        TcpInfo t = new TcpInfo(0, 1, 1, 1, 1, 1448, 1448, 1448, 0, 0, 0, 10, 1500, 0,
                0, 0, 0, 0, 0, 0, 0, 1, 1, "cubic", TcpInfo.Source.KERNEL_FULL);
        // IPv4 20 + TCP 20 + timestamps 12 = 52 B of headers on a 1448 B payload, + 38 B Ethernet framing
        assertEquals(52, BarFormatter.headerBytes(t, false));
        assertEquals(90.0 * 100 / 1538, BarFormatter.headerOverheadPct(t, false, false), 1e-9);
        assertEquals(52.0 * 100 / 1500, BarFormatter.headerOverheadPct(t, true, false), 1e-9);
        assertEquals(72, BarFormatter.headerBytes(t, true)); // IPv6
    }

    /** Real trace to localhost: the kernel answers the UDP probe with ICMP port unreachable. */
    @Test
    void traceLoopback() throws Exception {
        assertNull(Tracepath.unsupportedReason());
        List<Tracepath.Hop> hops = Tracepath.trace(InetAddress.getByName("127.0.0.1"), 3, 1000);
        Tracepath.Hop h = hops.get(0);
        System.out.println("TRACE hop1 " + h.address + " " + h.ms + "ms reached=" + h.reached);
        assertEquals(1, hops.size());
        assertEquals("127.0.0.1", h.address);
        assertTrue(h.reached);
        assertTrue(h.ms >= 0 && h.ms < 1000);
    }

    @Test
    void verdictOpenOnlyWhenEverythingPasses() {
        TcpInfo good = new TcpInfo(0, 1, 30_000, 2_000, 28_000, 1448, 1448, 1448, 0, 0, 0, 10, 1500, 0,
                0, 0, 0, 0, 0, 0, 0, 1 << 20, 1 << 20, "bbr", TcpInfo.Source.KERNEL_FULL);
        BarFormatter.Data d = new BarFormatter.Data();
        d.t = good; d.retxPerSec = 0; d.rwndCapped = 0; d.tps = 20; d.mspt = 5; d.cpuPct = 10;
        assertTrue(Verdict.failed(Verdict.evaluate(d, new Verdict.Limits())).isEmpty());

        d.tps = 17; d.cpuPct = 95;
        assertEquals(java.util.Arrays.asList("TPS", "CPU"), Verdict.failed(Verdict.evaluate(d, new Verdict.Limits())));

        // localhost with delayed ACKs (RTT ~25 ms) is healthy under the relaxed limits
        TcpInfo local = new TcpInfo(0, 1, 25_600, 10_900, 50, 65483, 536, 65483, 0, 0, 0, 10, 65536, 0,
                0, 0, 0, 0, 0, 0, 0, 1 << 20, 1 << 20, "bbr", TcpInfo.Source.KERNEL_FULL);
        d.t = local; d.tps = 20; d.cpuPct = 10; d.loopback = true;
        assertTrue(Verdict.failed(Verdict.evaluate(d, new Verdict.Limits())).isEmpty());
        // a real lossy, bloated player link fails
        TcpInfo bad = new TcpInfo(3, 1, 210_000, 60_000, 40_000, 1448, 1448, 1448, 9, 3, 2, 10, 1500, 50,
                0, 0, 0, 0, 0, 0, 0, 1 << 20, 1 << 20, "cubic", TcpInfo.Source.KERNEL_FULL);
        d.t = bad; d.loopback = false; d.retxPerSec = 12;
        assertEquals(java.util.Arrays.asList("state", "RTT", "jitter", "queue", "loss"),
                Verdict.failed(Verdict.evaluate(d, new Verdict.Limits())));
        assertEquals(java.util.Arrays.asList("CC"), Verdict.warned(Verdict.evaluate(d, new Verdict.Limits())));
        Verdict.Limits strict = new Verdict.Limits();
        strict.nonBbrFails = true; // non-bbr: fail
        assertTrue(Verdict.failed(Verdict.evaluate(d, strict)).contains("CC"));
    }

    /** A value is red exactly when its verdict check fails, orange in between, green when good. */
    @Test
    void redMeansTheCheckFails() {
        Verdict.Limits l = new Verdict.Limits();
        assertEquals("§a", BarFormatter.rttColor(70_000, l));
        assertEquals("§e", BarFormatter.rttColor(120_000, l));
        assertEquals("§c", BarFormatter.rttColor(151_000, l));
        assertEquals("§e", BarFormatter.retxColor(3, l));
        assertEquals("§c", BarFormatter.retxColor(6, l));
        assertEquals("§e", BarFormatter.tpsColor(19, l));
        assertEquals("§c", BarFormatter.tpsColor(17.9, l));
        assertEquals("§e", BarFormatter.msptColor(45, l));
        assertEquals("§c", BarFormatter.msptColor(51, l));

        // sweep many connections: every red value lines up with a failing check
        java.util.Random r = new java.util.Random(1);
        for (int i = 0; i < 2000; i++) {
            long rtt = r.nextInt(300_000), var = r.nextInt(100_000), min = Math.max(0, rtt - r.nextInt(200_000));
            String cc = r.nextBoolean() ? "bbr" : "cubic";
            TcpInfo t = new TcpInfo(0, 1, rtt, var, min, 1448, 1448, 1448, 0, 0, 0, 10, 1500, 0,
                    r.nextInt(400_000), 0, 0, 0, 0, 0, 0, 1 << 20, 1 << 20, cc, TcpInfo.Source.KERNEL_FULL);
            BarFormatter.Data d = new BarFormatter.Data();
            d.t = t; d.rwndCapped = 0;
            d.retxPerSec = r.nextInt(10); d.tps = 15 + r.nextDouble() * 5; d.mspt = r.nextDouble() * 70; d.cpuPct = r.nextDouble() * 100;
            java.util.List<Verdict.Check> checks = Verdict.evaluate(d, l);
            java.util.List<String> failed = Verdict.failed(checks), warned = Verdict.warned(checks);
            // yellow exactly when "could be better" (loss is also yellow when packets are lost but retx is fine)
            assertEquals(warned.contains("RTT"), BarFormatter.rttColor(rtt, l).equals("§e"));
            assertEquals(warned.contains("jitter"), BarFormatter.jitterColor(var, l).equals("§e"));
            assertEquals(warned.contains("queue"), BarFormatter.queueColor(t.queueDelayUs(), l).equals("§e"));
            assertEquals(warned.contains("TPS"), BarFormatter.tpsColor(d.tps, l).equals("§e"));
            assertEquals(warned.contains("MSPT"), BarFormatter.msptColor(d.mspt, l).equals("§e"));
            assertEquals(warned.contains("CPU"), BarFormatter.cpuColor(d.cpuPct, l).equals("§e"));
            assertEquals(warned.contains("CC"), cc.equals("cubic"));
            assertEquals(failed.contains("RTT"), BarFormatter.rttColor(rtt, l).equals("§c"));
            assertEquals(failed.contains("jitter"), BarFormatter.jitterColor(var, l).equals("§c"));
            assertEquals(failed.contains("queue"), BarFormatter.queueColor(t.queueDelayUs(), l).equals("§c"));
            assertEquals(failed.contains("loss"), BarFormatter.retxColor(d.retxPerSec, l).equals("§c"));
            assertEquals(failed.contains("unsent"), BarFormatter.unsentColor(t.notsentBytes(), l).equals("§c"));
            assertEquals(failed.contains("TPS"), BarFormatter.tpsColor(d.tps, l).equals("§c"));
            assertEquals(failed.contains("MSPT"), BarFormatter.msptColor(d.mspt, l).equals("§c"));
            assertEquals(failed.contains("CPU"), BarFormatter.cpuColor(d.cpuPct, l).equals("§c"));
            assertEquals(failed.contains("CC"), BarFormatter.ccColor(t, l).equals("§c"));
            // and it shows up that way in every mode
            String want = cc.equals("cubic") ? "§ecubic" : "§abbr";
            // the action bar grades the same values as the sidebar
            String bar = BarFormatter.format(BarFormatter.Mode.CLASSIC, d);
            assertTrue(bar.contains("RTT " + BarFormatter.rttColor(rtt, l)), bar);
            assertTrue(bar.contains("±" + BarFormatter.jitterColor(var, l)), bar);
            assertTrue(bar.contains("CPU " + BarFormatter.cpuColor(d.cpuPct, l)), bar);
            assertTrue(bar.contains("MSPT " + BarFormatter.msptColor(d.mspt, l)), bar);
            String sh = BarFormatter.format(BarFormatter.Mode.SHORT, d);
            assertTrue(sh.contains("retx " + BarFormatter.retxColor(d.retxPerSec, l)), sh);
            assertTrue(sh.contains("TPS " + BarFormatter.tpsColor(d.tps, l)), sh);
            assertTrue(BarFormatter.format(BarFormatter.Mode.CLASSIC, d).contains(want));
            assertTrue(BarFormatter.format(BarFormatter.Mode.SHORT, d).contains(want));
            assertTrue(String.join("", BarFormatter.sidebarLines(d)).contains(want));
        }
    }

    /** Heap and GC come from the real JVM: allocating garbage and forcing a GC is seen. */
    @Test
    void heapAndGcAreLive() throws Exception {
        ProcessStats p = new ProcessStats();
        p.sample();
        assertTrue(p.heapUsed() > 0 && p.heapMax() >= p.heapUsed());
        assertEquals(-1, p.secondsSinceGc(), 0.0);
        for (int i = 0; i < 50; i++) { byte[] junk = new byte[1 << 20]; junk[0] = 1; }
        System.gc();
        Thread.sleep(100);
        p.sample();
        assertTrue(p.secondsSinceGc() >= 0 && p.secondsSinceGc() < 5, "GC seen: " + p.secondsSinceGc());
    }

    /** The newer graded values follow the same rule: red exactly when their check fails. */
    @Test
    void serverAndMachineValuesAreGraded() {
        Verdict.Limits l = new Verdict.Limits();
        TcpInfo t = new TcpInfo(0, 1, 30_000, 2_000, 28_000, 1448, 1448, 1448, 0, 0, 0, 10, 1500, 0,
                0, 0, 0, 0, 0, 0, 0, 1 << 20, 1 << 20, "bbr", TcpInfo.Source.KERNEL_FULL);
        BarFormatter.Data d = new BarFormatter.Data();
        d.t = t; d.retxPerSec = 0; d.rwndCapped = 0; d.tps = 20; d.mspt = 5; d.cpuPct = 10;
        d.sysCpuPct = 20; d.sysMemUsed = 4L << 30; d.sysMemTotal = 16L << 30; d.heapAfterGcPct = 40;
        d.allocMBps = 300; d.pktInPerSec = 20; d.pktOutPerSec = 600;
        java.util.List<Verdict.Check> c = Verdict.evaluate(d, l);
        assertTrue(Verdict.failed(c).isEmpty() && Verdict.warned(c).isEmpty(), Verdict.warned(c).toString());

        d.sysCpuPct = 80; d.sysMemUsed = 14L << 30; d.heapAfterGcPct = 78; d.allocMBps = 1500; d.pktOutPerSec = 2000;
        assertEquals(java.util.Arrays.asList("sysCPU", "RAM", "heap", "alloc", "packets"), Verdict.warned(Verdict.evaluate(d, l)));

        d.sysCpuPct = 95; d.sysMemUsed = 15L << 30; d.heapAfterGcPct = 90; d.allocMBps = 3500; d.pktOutPerSec = 5000;
        assertEquals(java.util.Arrays.asList("sysCPU", "RAM", "heap", "alloc", "packets"), Verdict.failed(Verdict.evaluate(d, l)));
        assertEquals("§c", BarFormatter.ramColor(d.sysRamPct(), l));
        assertEquals("§c", BarFormatter.heapColor(90, l));
        String side = String.join("", BarFormatter.sidebarLines(d));
        assertTrue(side.contains("CPU §c95%"), side);
        assertTrue(side.contains("Alloc §c3500"), side);
        assertTrue(side.contains("↑§c5000"), side);
    }

    /** Machine CPU and RAM read from /proc, like top and free. */
    @Test
    void systemStatsFromProc() throws Exception {
        SystemStats s = new SystemStats();
        s.sample();
        Thread.sleep(60);
        s.sample();
        System.out.println("SYS cpu=" + s.cpuPct() + "% mem=" + (s.memUsed() >> 20) + "/" + (s.memTotal() >> 20) + " MB");
        assertTrue(s.memTotal() > 0 && s.memUsed() > 0 && s.memUsed() < s.memTotal());
        assertTrue(s.cpuPct() >= 0 && s.cpuPct() <= 100);
    }

    @Test
    void rollingRate() {
        RollingRate r = new RollingRate();
        for (int i = 0; i <= 20; i++) r.add(i * 50_000_000L, i * 100L); // 100 per tick, 20 ticks/s
        assertEquals(2000.0, r.perSecond(), 1e-6);
    }
}
