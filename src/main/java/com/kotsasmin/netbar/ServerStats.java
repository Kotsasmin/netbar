package com.kotsasmin.netbar;

import org.bukkit.Bukkit;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Live TPS and MSPT on any version.
 *
 * TPS is measured here: NetBar's task runs once per server tick, so counting its runs over the
 * last second gives the real ticks per second right now (works on 1.8 - 26.x, no server API).
 *
 * MSPT (time the server spent on each tick):
 *  - Paper getTickTimes() + getCurrentTick(): average of the last 20 ticks (last second)
 *  - else Paper getAverageTickTime(): last 100 ticks (5 s)
 *  - else the server's 100-entry tick-time array: last 100 ticks (5 s)
 */
final class ServerStats {
    private static final int WINDOW = 21; // 20 intervals = 1 s at 20 TPS

    private final long[] tickNanos = new long[WINDOW];
    private int head = -1, count = 0;

    private Method tickTimes, currentTick, averageTickTime;
    private Object nmsServer;
    private Field nmsTickTimes;
    private String msptSource = "none";

    ServerStats() {
        Object server = Bukkit.getServer();
        try {
            tickTimes = server.getClass().getMethod("getTickTimes");
            currentTick = Bukkit.class.getMethod("getCurrentTick");
            msptSource = "Paper tick times (last second)";
            return;
        } catch (Throwable ignored) {
            tickTimes = null;
            currentTick = null;
        }
        try {
            averageTickTime = server.getClass().getMethod("getAverageTickTime");
            msptSource = "Paper average tick time (last 5 s)";
            return;
        } catch (Throwable ignored) {
        }
        try {
            nmsServer = server.getClass().getMethod("getServer").invoke(server);
            for (Class<?> c = nmsServer.getClass(); c != null && c != Object.class && nmsTickTimes == null; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType() != long[].class || Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    long[] arr = (long[]) f.get(nmsServer);
                    if (arr != null && arr.length == 100) {
                        nmsTickTimes = f;
                        msptSource = "server tick times (last 5 s)";
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    String tpsSource() { return "measured: ticks in the last second"; }
    String msptSource() { return msptSource; }

    /** Call once per tick from the NetBar task. */
    void onTick() {
        head = (head + 1) % WINDOW;
        tickNanos[head] = System.nanoTime();
        if (count < WINDOW) count++;
    }

    /** Ticks per second over the last second, capped at 20. -1 until a second of samples exists. */
    double tps() {
        if (count < 2) return -1;
        int tail = (head - count + 1 + WINDOW) % WINDOW;
        double sec = (tickNanos[head] - tickNanos[tail]) / 1e9;
        return sec <= 0 ? -1 : Math.min(20.0, (count - 1) / sec);
    }

    /** Milliseconds per tick, or -1. */
    double mspt() {
        try {
            if (tickTimes != null) {
                long[] arr = (long[]) tickTimes.invoke(Bukkit.getServer());
                int now = ((Number) currentTick.invoke(null)).intValue();
                long sum = 0;
                int n = 0;
                for (int i = 1; i <= 20; i++) {
                    long v = arr[((now - i) % arr.length + arr.length) % arr.length];
                    if (v > 0) { sum += v; n++; }
                }
                return n == 0 ? -1 : sum / (double) n / 1e6;
            }
            if (averageTickTime != null) return ((Number) averageTickTime.invoke(Bukkit.getServer())).doubleValue();
            if (nmsTickTimes != null) {
                long[] arr = (long[]) nmsTickTimes.get(nmsServer);
                long sum = 0;
                int n = 0;
                for (long v : arr) if (v > 0) { sum += v; n++; }
                return n == 0 ? -1 : sum / (double) n / 1e6;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }
}
