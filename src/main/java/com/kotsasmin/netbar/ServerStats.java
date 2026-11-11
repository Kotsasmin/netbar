package com.kotsasmin.netbar;

import org.bukkit.Bukkit;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * TPS and MSPT on any version:
 *  TPS:  Paper Server#getTPS(), else the server's recentTps array (Spigot 1.8+).
 *  MSPT: Paper Server#getAverageTickTime(), else the server's 100-entry tick-time array.
 * Either can be unavailable; then it's left off the bar and /netbar status says why.
 */
final class ServerStats {
    private Method paperTps, paperMspt;
    private Object nmsServer;
    private Field recentTps, tickTimes;
    private String tpsSource = "none", msptSource = "none";

    ServerStats() {
        Object server = Bukkit.getServer();
        try {
            paperTps = server.getClass().getMethod("getTPS");
            tpsSource = "Paper getTPS()";
        } catch (Throwable ignored) {
        }
        try {
            paperMspt = server.getClass().getMethod("getAverageTickTime");
            msptSource = "Paper getAverageTickTime()";
        } catch (Throwable ignored) {
        }
        if (paperTps == null || paperMspt == null) {
            try {
                Method getServer = server.getClass().getMethod("getServer");
                nmsServer = getServer.invoke(server);
                for (Class<?> c = nmsServer.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (paperTps == null && recentTps == null && f.getType() == double[].class && f.getName().equals("recentTps")) {
                            f.setAccessible(true);
                            recentTps = f;
                            tpsSource = "server recentTps";
                        }
                        if (paperMspt == null && tickTimes == null && f.getType() == long[].class
                                && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                            f.setAccessible(true);
                            long[] arr = (long[]) f.get(nmsServer);
                            if (arr != null && arr.length == 100) {
                                tickTimes = f;
                                msptSource = "server tick-time array";
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    String tpsSource() { return tpsSource; }
    String msptSource() { return msptSource; }

    /** 1-minute average TPS, or -1. */
    double tps() {
        try {
            double[] t = null;
            if (paperTps != null) t = (double[]) paperTps.invoke(Bukkit.getServer());
            else if (recentTps != null) t = (double[]) recentTps.get(nmsServer);
            return t == null || t.length == 0 ? -1 : Math.min(20.0, t[0]);
        } catch (Throwable e) {
            return -1;
        }
    }

    /** Average milliseconds per tick, or -1. */
    double mspt() {
        try {
            if (paperMspt != null) return ((Number) paperMspt.invoke(Bukkit.getServer())).doubleValue();
            if (tickTimes != null) {
                long[] arr = (long[]) tickTimes.get(nmsServer);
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
