package com.kotsasmin.netbar;

import java.io.BufferedReader;
import java.io.FileReader;

/**
 * Whole-machine RAM and CPU, the way free and top see them (Linux):
 *  RAM: MemTotal and MemAvailable from /proc/meminfo, so page cache doesn't count as used.
 *  CPU: busy share of all cores from /proc/stat, averaged over the last second, sampled every tick.
 */
final class SystemStats {
    private static final int WINDOW = 21; // 20 intervals = 1 s at 20 TPS

    private final long[] busy = new long[WINDOW];
    private final long[] total = new long[WINDOW];
    private int head = -1, count = 0;
    private long memTotal = -1, memAvailable = -1;
    private double cpuPct = -1;
    private int ticks;

    void sample() {
        long[] cpu = readCpu();
        if (cpu != null) {
            head = (head + 1) % WINDOW;
            busy[head] = cpu[0];
            total[head] = cpu[1];
            if (count < WINDOW) count++;
            if (count >= 2) {
                int tail = (head - count + 1 + WINDOW) % WINDOW;
                long dt = total[head] - total[tail];
                if (dt > 0) cpuPct = (busy[head] - busy[tail]) * 100.0 / dt;
            }
        }
        if (ticks++ % 5 == 0) readMem(); // memory moves slowly; 4 reads a second is plenty
    }

    /** Machine CPU busy %, or -1 if /proc/stat isn't readable. */
    double cpuPct() { return cpuPct; }
    /** Machine RAM in use (total - available), bytes, or -1. */
    long memUsed() { return memTotal < 0 || memAvailable < 0 ? -1 : memTotal - memAvailable; }
    long memTotal() { return memTotal; }

    /** {busy jiffies, total jiffies} from the aggregate "cpu" line. */
    private static long[] readCpu() {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader("/proc/stat"));
            String line = r.readLine();
            if (line == null || !line.startsWith("cpu ")) return null;
            String[] p = line.trim().split("\\s+");
            long tot = 0, idle = 0;
            for (int i = 1; i < p.length && i <= 8; i++) { // user nice system idle iowait irq softirq steal
                long v = Long.parseLong(p[i]);
                tot += v;
                if (i == 4 || i == 5) idle += v; // idle + iowait
            }
            return new long[]{tot - idle, tot};
        } catch (Exception e) {
            return null;
        } finally {
            close(r);
        }
    }

    private void readMem() {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader("/proc/meminfo"));
            String line;
            long t = -1, a = -1;
            while ((line = r.readLine()) != null && (t < 0 || a < 0)) {
                if (line.startsWith("MemTotal:")) t = kb(line);
                else if (line.startsWith("MemAvailable:")) a = kb(line);
            }
            memTotal = t;
            memAvailable = a;
        } catch (Exception e) {
            memTotal = -1;
        } finally {
            close(r);
        }
    }

    private static long kb(String line) {
        String[] p = line.trim().split("\\s+");
        return Long.parseLong(p[1]) * 1024L;
    }

    private static void close(BufferedReader r) {
        try {
            if (r != null) r.close();
        } catch (Exception ignored) {
        }
    }
}
