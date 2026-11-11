package com.kotsasmin.netbar;

import java.lang.management.ManagementFactory;

/**
 * JVM allocation rate and process CPU, sampled every tick.
 * Each tick adds a sample and the rates are taken over the last second of samples, so the
 * values move every tick without the noise of a single 50 ms slice.
 */
final class ProcessStats {
    private static final int WINDOW = 21; // 20 tick intervals = 1 s at 20 TPS

    private final com.sun.management.ThreadMXBean threads;
    private final com.sun.management.OperatingSystemMXBean os;
    private final int cpus = Runtime.getRuntime().availableProcessors();

    private final long[] nanos = new long[WINDOW];
    private final long[] alloc = new long[WINDOW];
    private final long[] cpuNanos = new long[WINDOW];
    private int head = -1, count = 0;
    /** Bytes from threads that exited drop out of the JVM total; this keeps the sum monotonic. */
    private long allocOffset = 0, lastRawAlloc = -1;

    private double allocMBps, cpuPct;

    ProcessStats() {
        threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        if (threads.isThreadAllocatedMemorySupported() && !threads.isThreadAllocatedMemoryEnabled()) {
            threads.setThreadAllocatedMemoryEnabled(true);
        }
    }

    void sample() {
        long raw = threads.getTotalThreadAllocatedBytes();
        if (lastRawAlloc >= 0 && raw < lastRawAlloc) allocOffset += lastRawAlloc - raw;
        lastRawAlloc = raw;

        head = (head + 1) % WINDOW;
        nanos[head] = System.nanoTime();
        alloc[head] = raw + allocOffset;
        cpuNanos[head] = os.getProcessCpuTime();
        if (count < WINDOW) count++;
        if (count < 2) return;

        int tail = (head - count + 1 + WINDOW) % WINDOW;
        double sec = (nanos[head] - nanos[tail]) / 1e9;
        if (sec <= 0) return;
        allocMBps = (alloc[head] - alloc[tail]) / sec / (1024.0 * 1024.0);
        if (cpuNanos[head] >= 0 && cpuNanos[tail] >= 0) {
            cpuPct = (cpuNanos[head] - cpuNanos[tail]) / 1e9 / sec / cpus * 100.0;
        }
    }

    double allocMBps() { return allocMBps; }
    double cpuPct() { return cpuPct; }
}
