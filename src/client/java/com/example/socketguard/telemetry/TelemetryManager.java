package com.example.socketguard.telemetry;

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

    // Hardware stats
    public double allocMbPerSec = 0.0;
    public double cpuPercentage = 0.0;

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
    public int flyTicks = 0;

    // Internal trackers
    private long lastTickTime = System.currentTimeMillis();
    private long lastAllocTime = System.currentTimeMillis();
    private long lastAllocatedMemory = 0;
    
    private final OperatingSystemMXBean osBean;

    private TelemetryManager() {
        osBean = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        // For testing layout:
        rtt = 20.6;
        rttVariance = 14.6;
        mss = "jumbo (8948/5774 adv:8948)";
        cwndKb = 13.0 * 1024; // 13.0 MB
        bufSendMb = 8.0;
        bufRecvMb = 8.0;
        throughputKbps = 646449;
        allocMbPerSec = 621.8;
        tcpOpen = true;
        sndbufCap = true;
    }

    public void tick(Minecraft client) {
        long now = System.currentTimeMillis();
        long dt = now - lastTickTime;
        if (dt >= 50) { // ~20 ticks per sec
            updateHardwareStats(now);
            updatePlayerStats(client);
            lastTickTime = now;
        }
    }

    private void updateHardwareStats(long now) {
        // CPU
        double cpuLoad = osBean.getProcessCpuLoad();
        if (cpuLoad >= 0) {
            cpuPercentage = cpuLoad * 100.0;
        }

        // Memory Alloc/s
        long currentMem = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long dtAlloc = now - lastAllocTime;
        if (dtAlloc >= 1000) {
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

    private void updatePlayerStats(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        // spd
        Vec3 vel = player.getDeltaMovement();
        double horizontalSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        speedBps = horizontalSpeed * 20.0;

        // gnd
        grounded = player.onGround();

        // FovS
        fovScale = client.options.fov().get().doubleValue(); 
        
        // coll
        collH = player.horizontalCollision ? 1 : 0;
        collV = player.verticalCollision ? 1 : 0;

        // lim (Friction / Drag) - simplify to block friction below player or generic values
        frictionLim = player.getBlockStateOn().getBlock().getFriction();

        // fly
        if (player.getAbilities().flying) {
            flyTicks++;
        } else {
            flyTicks = 0;
        }
    }

    public void registerClick(boolean isLeft) {
        // We'll implement a proper CPS queue later, for now just increment to test
        if (isLeft) cpsLeft++;
        else cpsRight++;
    }
}
