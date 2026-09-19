package com.gridedge.concurrent;

import java.util.Objects;

/**
 * Bounded single-producer / single-consumer queue on a ring of array slots.
 *
 * <p>Exactly one thread may add ({@link #offer}, {@link #put}) and exactly one other thread may
 * remove ({@link #poll}, {@link #take}). Under that rule no locks and no compare-and-swap are needed:
 * <ul>
 *   <li>{@code tail} (next slot to write) is only written by the producer and {@code head} (next
 *       slot to read) only by the consumer. Both only ever grow; slot = counter &amp; mask.</li>
 *   <li>Visibility (Java Memory Model): the producer stores the element and then publishes the new
 *       tail with a <em>release</em> store. The consumer reads the tail with an <em>acquire</em> load
 *       before it reads the slot. Release/acquire creates a happens-before edge, so the consumer is
 *       guaranteed to see the element. The same pairing on {@code head} tells the producer that a
 *       slot is free again.</li>
 *   <li>Each side caches the other side's counter and re-reads the shared one only when the cache
 *       says "full" or "empty", which keeps cache-line traffic between the cores low.</li>
 *   <li>{@code head} and {@code tail} are padded against false sharing (see {@link PaddedCounter}).</li>
 * </ul>
 * Waiting in {@link #put} and {@link #take} is a busy spin that yields the core after a while:
 * lowest latency, at the price of burning CPU while idle.
 */
public final class SpscRingBuffer<E> implements MessageQueue<E> {

    private static final int SPINS_BEFORE_YIELD = 100;

    private final Object[] slots;
    private final int mask;
    private final PaddedCounter head = new PaddedCounter(); // next slot to read (consumer)
    private final PaddedCounter tail = new PaddedCounter(); // next slot to write (producer)
    private long cachedHead; // producer's last known head
    private long cachedTail; // consumer's last known tail

    /** @param capacity rounded up to the next power of two */
    public SpscRingBuffer(int capacity) {
        if (capacity < 1 || capacity > 1 << 30) {
            throw new IllegalArgumentException("capacity must be between 1 and 2^30: " + capacity);
        }
        int size = Integer.highestOneBit(capacity);
        if (size < capacity) {
            size <<= 1;
        }
        this.slots = new Object[size];
        this.mask = size - 1;
    }

    public int capacity() {
        return slots.length;
    }

    /** Adds an element if there is room; returns false when the queue is full. Producer only. */
    @Override
    public boolean offer(E element) {
        Objects.requireNonNull(element, "element"); // null means "empty slot"
        long currentTail = tail.getPlain(); // we are the only writer of tail
        if (currentTail - cachedHead >= slots.length) {
            cachedHead = head.getAcquire(); // how far has the consumer got?
            if (currentTail - cachedHead >= slots.length) {
                return false;
            }
        }
        slots[(int) currentTail & mask] = element; // a plain write ...
        tail.setRelease(currentTail + 1);           // ... made visible by the release store
        return true;
    }

    /** Removes the oldest element, or returns null when the queue is empty. Consumer only. */
    @Override
    @SuppressWarnings("unchecked")
    public E poll() {
        long currentHead = head.getPlain(); // we are the only writer of head
        if (currentHead >= cachedTail) {
            cachedTail = tail.getAcquire(); // has the producer published more?
            if (currentHead >= cachedTail) {
                return null;
            }
        }
        int slot = (int) currentHead & mask;
        E element = (E) slots[slot];
        slots[slot] = null;                // do not keep the element alive
        head.setRelease(currentHead + 1);  // hand the slot back to the producer
        return element;
    }

    @Override
    public void put(E element) throws InterruptedException {
        int spins = 0;
        while (!offer(element)) {
            spins = idle(spins);
        }
    }

    @Override
    public E take() throws InterruptedException {
        int spins = 0;
        E element;
        while ((element = poll()) == null) {
            spins = idle(spins);
        }
        return element;
    }

    private static int idle(int spins) throws InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        if (spins < SPINS_BEFORE_YIELD) {
            Thread.onSpinWait(); // a hint to the CPU that we are in a spin loop
        } else {
            Thread.yield();      // let another thread use the core
        }
        return spins + 1;
    }
}
