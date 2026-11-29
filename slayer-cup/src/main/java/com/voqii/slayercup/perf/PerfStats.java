package com.voqii.slayercup.perf;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/** Lock-free timing of one handler: count, sum, max and a 1024-sample ring for p99. */
public final class PerfStats {
    private static final int RING = 1024;
    private final LongAdder count = new LongAdder();
    private final LongAdder sum = new LongAdder();
    private final AtomicLong max = new AtomicLong();
    private final long[] ring = new long[RING];
    private final AtomicLong next = new AtomicLong();

    public void record(long nanos) {
        count.increment();
        sum.add(nanos);
        max.accumulateAndGet(nanos, Math::max);
        ring[(int) (next.getAndIncrement() % RING)] = nanos;
    }

    public long count() {
        return count.sum();
    }

    public String summary() {
        long n = count.sum();
        if (n == 0) {
            return "count=0";
        }
        int filled = (int) Math.min(n, RING);
        long[] copy = Arrays.copyOf(ring, filled);
        Arrays.sort(copy);
        long p99 = copy[Math.min(filled - 1, (int) Math.ceil(filled * 0.99) - 1)];
        return "count=" + n + " mean=" + us(sum.sum() / n) + " p99=" + us(p99) + " max=" + us(max.get());
    }

    private static String us(long nanos) {
        if (nanos >= 1_000_000) {
            return String.format("%.2fms", nanos / 1e6);
        }
        return String.format("%.1fus", nanos / 1e3);
    }
}
