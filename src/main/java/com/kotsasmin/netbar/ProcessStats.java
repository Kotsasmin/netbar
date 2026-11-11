package com.kotsasmin.netbar;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Method;

/**
 * JVM allocation rate and process CPU, sampled every tick and averaged over the last second,
 * so the values move every tick without the noise of a single 50 ms slice.
 *
 * Uses the com.sun.management extensions through reflection so it runs on Java 8 - 27:
 * total allocated bytes comes from getTotalThreadAllocatedBytes() on Java 14+, or the sum over
 * all live threads on older Java.
 */
final class ProcessStats {
    private static final int WINDOW = 21; // 20 tick intervals = 1 s at 20 TPS

    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final Object os = ManagementFactory.getOperatingSystemMXBean();
    private final int cpus = Runtime.getRuntime().availableProcessors();
    private Method totalAlloc, perThreadAlloc, cpuTime;
    private String allocSource = "none", cpuSource = "none";

    private final long[] nanos = new long[WINDOW];
    private final long[] alloc = new long[WINDOW];
    private final long[] cpuNanos = new long[WINDOW];
    private int head = -1, count = 0;
    /** Bytes from threads that exited drop out of the JVM total; this keeps the sum monotonic. */
    private long allocOffset = 0, lastRawAlloc = -1;

    private double allocMBps = -1, cpuPct = -1;

    // Heap: used climbs as the server allocates and drops when a garbage collection runs.
    private final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
    private long heapUsed = -1, heapMax = -1;
    private long lastGcCount = -1, lastGcNanos = Long.MIN_VALUE;
    /** Heap in use right after the last GC: the live data, i.e. the real memory pressure. */
    private long heapAfterGc = -1;

    ProcessStats() {
        try {
            Class<?> sunThreads = Class.forName("com.sun.management.ThreadMXBean");
            if (sunThreads.isInstance(threads)) {
                Method supported = sunThreads.getMethod("isThreadAllocatedMemorySupported");
                if ((Boolean) supported.invoke(threads)) {
                    Method enabled = sunThreads.getMethod("isThreadAllocatedMemoryEnabled");
                    if (!(Boolean) enabled.invoke(threads)) {
                        sunThreads.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(threads, true);
                    }
                    try {
                        totalAlloc = sunThreads.getMethod("getTotalThreadAllocatedBytes");
                        allocSource = "JVM total allocated bytes";
                    } catch (NoSuchMethodException e) {
                        perThreadAlloc = sunThreads.getMethod("getThreadAllocatedBytes", long[].class);
                        allocSource = "sum of per-thread allocated bytes (Java < 14)";
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> sunOs = Class.forName("com.sun.management.OperatingSystemMXBean");
            if (sunOs.isInstance(os)) {
                cpuTime = sunOs.getMethod("getProcessCpuTime");
                cpuSource = "process CPU time";
            }
        } catch (Throwable ignored) {
        }
    }

    String allocSource() { return allocSource; }
    String cpuSource() { return cpuSource; }

    void sample() {
        sampleHeap();
        long raw = rawAlloc();
        if (raw >= 0) {
            if (lastRawAlloc >= 0 && raw < lastRawAlloc) allocOffset += lastRawAlloc - raw;
            lastRawAlloc = raw;
        }
        head = (head + 1) % WINDOW;
        nanos[head] = System.nanoTime();
        alloc[head] = raw < 0 ? -1 : raw + allocOffset;
        cpuNanos[head] = rawCpu();
        if (count < WINDOW) count++;
        if (count < 2) return;

        int tail = (head - count + 1 + WINDOW) % WINDOW;
        double sec = (nanos[head] - nanos[tail]) / 1e9;
        if (sec <= 0) return;
        allocMBps = alloc[head] < 0 || alloc[tail] < 0 ? -1 : (alloc[head] - alloc[tail]) / sec / (1024.0 * 1024.0);
        cpuPct = cpuNanos[head] < 0 || cpuNanos[tail] < 0 ? -1 : (cpuNanos[head] - cpuNanos[tail]) / 1e9 / sec / cpus * 100.0;
    }

    private void sampleHeap() {
        try {
            MemoryUsage h = memory.getHeapMemoryUsage();
            heapUsed = h.getUsed();
            heapMax = h.getMax() > 0 ? h.getMax() : h.getCommitted();
        } catch (Throwable e) {
            heapUsed = -1;
        }
        long count = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            long c = gc.getCollectionCount();
            if (c > 0) count += c;
        }
        if (lastGcCount >= 0 && count > lastGcCount) {
            lastGcNanos = System.nanoTime();
            heapAfterGc = heapUsed; // sampled the same tick the collection count went up
        }
        lastGcCount = count;
    }

    /** Heap in use right now, bytes, or -1. */
    long heapUsed() { return heapUsed; }
    /** Max heap (-Xmx), or committed heap if there's no max. */
    long heapMax() { return heapMax; }
    /** Heap left after the last GC, as % of max, or -1 until a GC has been seen. */
    double heapAfterGcPct() {
        return heapAfterGc < 0 || heapMax <= 0 ? -1 : heapAfterGc * 100.0 / heapMax;
    }

    /** Seconds since the last garbage collection NetBar saw, or -1 if none yet. */
    double secondsSinceGc() {
        return lastGcNanos == Long.MIN_VALUE ? -1 : (System.nanoTime() - lastGcNanos) / 1e9;
    }

    private long rawAlloc() {
        try {
            if (totalAlloc != null) return (Long) totalAlloc.invoke(threads);
            if (perThreadAlloc != null) {
                long[] per = (long[]) perThreadAlloc.invoke(threads, (Object) threads.getAllThreadIds());
                long sum = 0;
                for (long v : per) if (v > 0) sum += v;
                return sum;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private long rawCpu() {
        try {
            return cpuTime == null ? -1 : (Long) cpuTime.invoke(os);
        } catch (Throwable e) {
            return -1;
        }
    }

    /** MB/s, or -1 if this JVM can't measure it. */
    double allocMBps() { return allocMBps; }
    /** Percent of all cores, or -1. */
    double cpuPct() { return cpuPct; }
}
