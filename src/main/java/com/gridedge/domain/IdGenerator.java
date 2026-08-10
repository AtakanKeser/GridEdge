package com.gridedge.domain;

/**
 * Hands out increasing ids (order ids, trade ids, ...).
 *
 * <p>Not thread-safe on purpose: every generator is owned by exactly one thread, so a plain
 * {@code long} counter is enough.
 */
public final class IdGenerator {

    private long next;

    public IdGenerator(long firstId) {
        this.next = firstId;
    }

    public long next() {
        return next++;
    }
}
