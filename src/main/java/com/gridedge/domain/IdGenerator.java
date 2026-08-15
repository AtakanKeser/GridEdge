package com.gridedge.domain;

/**
 * Hands out increasing ids (order ids, trade ids, ...).
 *
 * <p>Not thread-safe on purpose: every generator is owned by exactly one thread, so a plain
 * {@code long} counter is enough.
 */
public final class IdGenerator {

    /** Size of the id range reserved for each instrument. */
    public static final long IDS_PER_INSTRUMENT = 1_000_000_000L;

    private long next;

    public IdGenerator(long firstId) {
        this.next = firstId;
    }

    /**
     * Generator for the id range of one instrument: instrument 3 uses 3_000_000_001, 3_000_000_002, ...
     * Per-instrument ranges keep ids independent of how instruments are interleaved or spread over
     * threads, which keeps simulations reproducible.
     */
    public static IdGenerator forInstrument(int instrumentId) {
        return new IdGenerator(instrumentId * IDS_PER_INSTRUMENT + 1);
    }

    public long next() {
        return next++;
    }
}
