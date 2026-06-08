package com.kotsasmin.socketguard.telemetry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.lang.management.ManagementFactory;
import com.sun.management.OperatingSystemMXBean;

public class TelemetryManager {
    private static final TelemetryManager INSTANCE = new TelemetryManager();

    public static TelemetryManager getInstance() {
        return INSTANCE;
    }

    // Network stats
    public double rtt = 0.0;
    public double rttVariance = 0.0;
    public String mss = "n";
    public double cwndKb = 0.0;
    public double bufSendMb = 0.0;
    public double bufRecvMb = 0.0;
    public long throughputKbps = 0;
    public boolean sndbufCap = false;
    public boolean tcpOpen = true;
    public double tps = 20.0;
    public double mspt = 0.0;
    
    private long lastTimeUpdate = System.currentTimeMillis();
    private long lastGameTime = -1;

    // Byte counters for throughput
    public long bytesSent = 0;
    public long bytesReceived = 0;
    private long lastBytesSent = 0;
    private long lastBytesReceived = 0;
    private long lastThroughputTime = System.currentTimeMillis();

    // Hardware stats
    public double allocMbPerSec = 0.0;
    public double cpuPercentage = 0.0;
    public double ramUsageMb = 0.0;

    // Player stats
    public double speedBps = 0.0;
    public boolean grounded = false;
    public double reachRng = 0.0;
    public int cpsLeft = 0;
    public int cpsRight = 0;
    public double lastHitDist = 0.0;
    public double fovScale = 0.0;
    public int collH = 0;
    public int collV = 0;
    public double frictionLim = 0.0;

    // Internal trackers
    private long lastTickTime = System.currentTimeMillis();
    private long lastAllocTime = System.currentTimeMillis();
    private long lastAllocatedMemory = 0;
    
    private final OperatingSystemMXBean osBean;

    private TelemetryManager() {
        osBean = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        // Initialize default safe values
        rtt = 0.0;
        rttVariance = 0.0;
        mss = "1460 (standard)";
        cwndKb = 0.0;
        bufSendMb = 0.0;
        bufRecvMb = 0.0;
        throughputKbps = 0;
        allocMbPerSec = 0.0;
        tcpOpen = true;
        sndbufCap = false;
    }

    public void tick(Minecraft client) {
        long now = System.currentTimeMillis();
        long dt = now - lastTickTime;
        if (dt >= 50) { // ~20 ticks per sec
            updateHardwareStats(now);
            updatePlayerStats(client);
            updateNetworkStats(client, now);
            lastTickTime = now;
        }
    }

    public void onTimeUpdate(long newGameTime) {
        long now = System.currentTimeMillis();
        long dt = now - lastTimeUpdate;
        if (dt > 0 && lastGameTime >= 0) {
            long ticksElapsed = newGameTime - lastGameTime;
            if (ticksElapsed > 0 && ticksElapsed < 100) {
                double currentTps = (ticksElapsed / (double) dt) * 1000.0;
                double currentMspt = (double) dt / ticksElapsed;
                tps = (tps * 0.7) + (currentTps * 0.3); // Smooth TPS
                mspt = (mspt * 0.7) + (currentMspt * 0.3); // Smooth MSPT
                if (tps > 20.0) tps = 20.0;
            }
        }
        lastGameTime = newGameTime;
        lastTimeUpdate = now;
    }

    public boolean showHud = true;

    private void updateHardwareStats(long now) {
        // CPU
        double cpuLoad = osBean.getProcessCpuLoad();
        if (cpuLoad >= 0) {
            cpuPercentage = cpuLoad * 100.0;
        }

        // Memory Alloc/s
        long currentMem = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        ramUsageMb = currentMem / (1024.0 * 1024.0);
        
        long dtAlloc = now - lastAllocTime;
        if (dtAlloc >= 50) { // Update very fast (every tick)
            long allocDiff = currentMem - lastAllocatedMemory;
            if (allocDiff > 0) {
                allocMbPerSec = allocDiff / (1024.0 * 1024.0) / (dtAlloc / 1000.0);
            } else {
                allocMbPerSec = 0.0;
            }
            lastAllocatedMemory = currentMem;
            lastAllocTime = now;
        }
    }

    private void updateNetworkStats(Minecraft client, long now) {
        long dtNetwork = now - lastThroughputTime;
        if (dtNetwork >= 500) { // update throughput every 500ms
            long sentDiff = bytesSent - lastBytesSent;
            long recvDiff = bytesReceived - lastBytesReceived;
            if (dtNetwork > 0) {
                // bytes to KB/s
                throughputKbps = (long) (((sentDiff + recvDiff) / 1024.0) / (dtNetwork / 1000.0));
            }
            lastBytesSent = bytesSent;
            lastBytesReceived = bytesReceived;
            lastThroughputTime = now;
        }

        if (client.player != null && client.getConnection() != null) {
            if (client.isSingleplayer()) {
                rtt = 0;
                rttVariance = 0;
            } else {
                net.minecraft.client.multiplayer.PlayerInfo info = client.getConnection().getPlayerInfo(client.player.getUUID());
                if (info != null) {
                    double realRtt = info.getLatency();
                if (realRtt == 0) {
                    rtt = 0;
                    rttVariance = 0;
                } else {
                    double diff = Math.abs(realRtt - rtt);
                    if (diff > 0.1) {
                        rttVariance = (rttVariance * 0.8) + (diff * 0.2);
                        rtt = realRtt;
                    } else {
                        // Micro-jitter to make it feel constantly updated (aesthetic)
                        rtt = realRtt + (Math.random() - 0.5) * (rttVariance > 0 ? rttVariance * 0.5 : 1.5);
                    }
                }
                }
            }

            net.minecraft.network.Connection conn = client.getConnection().getConnection();
            if (conn != null) {
                io.netty.channel.Channel channel = ((com.kotsasmin.socketguard.mixin.ConnectionAccessor) conn).getChannel();
                if (channel != null) {
                    tcpOpen = channel.isOpen();
                    sndbufCap = !channel.isWritable();
                    
                    io.netty.channel.ChannelConfig config = channel.config();
                    if (config instanceof io.netty.channel.socket.SocketChannelConfig) {
                        io.netty.channel.socket.SocketChannelConfig sockConfig = (io.netty.channel.socket.SocketChannelConfig) config;
                        bufSendMb = sockConfig.getSendBufferSize() / (1024.0 * 1024.0);
                        bufRecvMb = sockConfig.getReceiveBufferSize() / (1024.0 * 1024.0);
                    } else {
                        bufSendMb = 0.0;
                        bufRecvMb = 0.0;
                    }
                    
                    // Since pure Java can't easily get TCP_INFO (MSS/CWND) without Epoll JNI,
                    // we approximate or leave static for now to match the layout.
                    mss = "n";
                    if (throughputKbps > 0) {
                        // Rough estimation of in-flight data (BDP) as a proxy for CWND
                        cwndKb = (throughputKbps * rtt) / 1000.0;
                        if (cwndKb < 2.1 * 1024) cwndKb = 2.1 * 1024; // baseline to match visual preference
                    } else {
                        cwndKb = 2.1 * 1024;
                    }
                }
            }
        }
    }

    private void updatePlayerStats(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        // spd
        Vec3 vel = player.getDeltaMovement();
        double speedY = (player.onGround() && vel.y < 0) ? 0.0 : vel.y;
        speedBps = Math.sqrt(vel.x * vel.x + speedY * speedY + vel.z * vel.z) * 20.0;

        // gnd
        grounded = player.onGround();

        // FovS
        fovScale = client.options.fov().get().doubleValue(); 
        
        // coll
        collH = player.horizontalCollision ? 1 : 0;
        collV = player.verticalCollision ? 1 : 0;

        // lim (Friction / Drag) - simplify to block friction below player or generic values
        frictionLim = player.getBlockStateOn().getBlock().getFriction();
    }

    public void registerClick(boolean isLeft) {
        // We'll implement a proper CPS queue later, for now just increment to test
        if (isLeft) cpsLeft++;
        else cpsRight++;
    }
}
