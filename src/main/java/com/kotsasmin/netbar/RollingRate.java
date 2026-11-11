package com.kotsasmin.netbar;

/**
 * Per-second rate of a cumulative counter, over the last second of per-tick samples.
 * Updated every tick, so the value moves every tick without single-tick jitter.
 */
final class RollingRate {
    private static final int WINDOW = 21; // 20 intervals = 1 s at 20 TPS

    private final long[] nanos = new long[WINDOW];
    private final long[] values = new long[WINDOW];
    private int head = -1, count = 0;

    /** @param value cumulative counter; negative means unavailable and resets the window. */
    void add(long nowNanos, long value) {
        if (value < 0) {
            count = 0;
            return;
        }
        head = (head + 1) % WINDOW;
        nanos[head] = nowNanos;
        values[head] = value;
        if (count < WINDOW) count++;
    }

    /** Units per second, or -1 if there aren't two samples yet. */
    double perSecond() {
        if (count < 2) return -1;
        int tail = (head - count + 1 + WINDOW) % WINDOW;
        double sec = (nanos[head] - nanos[tail]) / 1e9;
        if (sec <= 0) return -1;
        return Math.max(0, values[head] - values[tail]) / sec;
    }
}
