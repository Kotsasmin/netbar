package com.kotsasmin.netbar;

import java.lang.management.ManagementFactory;

/** JVM allocation rate and process CPU load, sampled once per bar refresh. */
final class ProcessStats {
    private final com.sun.management.ThreadMXBean threads;
    private final com.sun.management.OperatingSystemMXBean os;
    private long lastAlloc = -1, lastNanos;
    private double allocMBps, cpuPct;

    ProcessStats() {
        threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        if (threads.isThreadAllocatedMemorySupported() && !threads.isThreadAllocatedMemoryEnabled()) {
            threads.setThreadAllocatedMemoryEnabled(true);
        }
    }

    void sample() {
        long now = System.nanoTime();
        long alloc = threads.getTotalThreadAllocatedBytes();
        if (lastAlloc >= 0 && alloc >= 0) {
            double sec = (now - lastNanos) / 1e9;
            // Bytes from threads that exited drop out of the total; clamp so that never shows as negative.
            long delta = Math.max(0, alloc - lastAlloc);
            if (sec > 0) allocMBps = delta / sec / (1024.0 * 1024.0);
        }
        lastAlloc = alloc;
        lastNanos = now;
        double load = os.getProcessCpuLoad();
        if (load >= 0) cpuPct = load * 100.0;
    }

    double allocMBps() { return allocMBps; }
    double cpuPct() { return cpuPct; }
}
