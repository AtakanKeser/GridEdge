package com.gridedge.concurrent;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * A {@code long} counter that sits alone on its cache line, with explicit memory-ordering access.
 *
 * <p>Why the padding: the ring buffer's head is written by the consumer and its tail by the
 * producer. If both counters shared a cache line (64 bytes on x86, 128 bytes on Apple silicon),
 * every write by one thread would invalidate the line in the other core's cache, although they
 * never touch the same variable ("false sharing"). Fifteen unused longs on each side keep the
 * value on a line of its own. The padding is split over a small class hierarchy because the JVM
 * may reorder fields within a class, but always lays out superclass fields first.
 */
final class PaddedCounter extends PaddedCounterValue {

    @SuppressWarnings("unused")
    private long p01, p02, p03, p04, p05, p06, p07, p08, p09, p10, p11, p12, p13, p14, p15;

    private static final VarHandle VALUE;

    static {
        try {
            VALUE = MethodHandles.lookup().findVarHandle(PaddedCounterValue.class, "value", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** Plain read: only for the thread that writes the counter itself. */
    long getPlain() {
        return (long) VALUE.get(this);
    }

    /** Acquire read: everything written before the matching release store is visible afterwards. */
    long getAcquire() {
        return (long) VALUE.getAcquire(this);
    }

    /** Release store: everything this thread wrote before becomes visible to an acquire reader. */
    void setRelease(long newValue) {
        VALUE.setRelease(this, newValue);
    }
}

/** Padding in front of the value. */
abstract class PaddedCounterPadding {
    @SuppressWarnings("unused")
    private long p01, p02, p03, p04, p05, p06, p07, p08, p09, p10, p11, p12, p13, p14, p15;
}

/** The value itself, between the two paddings. */
abstract class PaddedCounterValue extends PaddedCounterPadding {
    long value;
}
