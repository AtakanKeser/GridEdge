package com.gridedge.util;

import java.util.Objects;

/**
 * Hash map from primitive {@code long} keys to objects, without boxing.
 *
 * <p>A {@code HashMap<Long, V>} turns every key into a {@code Long} object, allocates a node per
 * entry and calls {@code Long.equals} while searching. This map keeps keys and values in two
 * parallel arrays instead ("open addressing"):
 * <ul>
 *   <li>a key is hashed to a slot; if the slot is taken by another key, the next slots are tried
 *       one by one (linear probing), which is very cache friendly;</li>
 *   <li>an empty slot is a slot whose value is {@code null}, so values must not be null;</li>
 *   <li>removing an entry moves the following entries of the same probe run back into the hole
 *       ("backward shift deletion"), so no deleted-markers pile up;</li>
 *   <li>the table doubles when it gets half full, keeping probe runs short.</li>
 * </ul>
 * Not thread-safe, like the order books that use it.
 */
public final class LongHashMap<V> {

    private static final int MIN_CAPACITY = 16;

    private long[] keys;
    private Object[] values; // null marks an empty slot
    private int mask;        // capacity - 1 (capacity is a power of two)
    private int shift;       // 64 - log2(capacity): how far the hash is shifted to pick a slot
    private int size;

    public LongHashMap() {
        allocate(MIN_CAPACITY);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public boolean containsKey(long key) {
        return get(key) != null;
    }

    /** Returns the value of {@code key}, or {@code null}. */
    @SuppressWarnings("unchecked")
    public V get(long key) {
        for (int slot = slotOf(key); values[slot] != null; slot = (slot + 1) & mask) {
            if (keys[slot] == key) {
                return (V) values[slot];
            }
        }
        return null;
    }

    /** Stores {@code value} under {@code key}; returns the previous value or {@code null}. */
    @SuppressWarnings("unchecked")
    public V put(long key, V value) {
        Objects.requireNonNull(value, "value");
        int slot = slotOf(key);
        for (; values[slot] != null; slot = (slot + 1) & mask) {
            if (keys[slot] == key) {
                V previous = (V) values[slot];
                values[slot] = value;
                return previous;
            }
        }
        keys[slot] = key;
        values[slot] = value;
        if (++size > (mask + 1) / 2) {
            allocateAndRehash((mask + 1) * 2);
        }
        return null;
    }

    /** Removes {@code key}; returns its value or {@code null} if it was not there. */
    @SuppressWarnings("unchecked")
    public V remove(long key) {
        for (int slot = slotOf(key); values[slot] != null; slot = (slot + 1) & mask) {
            if (keys[slot] == key) {
                V removed = (V) values[slot];
                closeHole(slot);
                size--;
                return removed;
            }
        }
        return null;
    }

    /**
     * Backward shift deletion: walks the probe run after the hole and moves back every entry whose
     * home slot lies at or before the hole, so lookups never stop early at the hole.
     */
    private void closeHole(int hole) {
        for (int next = (hole + 1) & mask; values[next] != null; next = (next + 1) & mask) {
            int home = slotOf(keys[next]);
            if (((next - home) & mask) >= ((next - hole) & mask)) {
                keys[hole] = keys[next];
                values[hole] = values[next];
                hole = next;
            }
        }
        values[hole] = null;
    }

    /**
     * Fibonacci hashing: multiplying by 2^64 / golden ratio and keeping the top bits spreads keys
     * evenly over the table. A plain "key modulo capacity" was measured to be much slower: our
     * order ids are sequential, so with linear probing they pile up into long runs of occupied
     * slots that every miss and every removal has to walk through.
     */
    private int slotOf(long key) {
        return (int) ((key * 0x9E3779B97F4A7C15L) >>> shift);
    }

    private void allocate(int capacity) {
        keys = new long[capacity];
        values = new Object[capacity];
        mask = capacity - 1;
        shift = 64 - Integer.numberOfTrailingZeros(capacity);
    }

    private void allocateAndRehash(int capacity) {
        long[] oldKeys = keys;
        Object[] oldValues = values;
        allocate(capacity);
        for (int i = 0; i < oldValues.length; i++) {
            if (oldValues[i] != null) {
                int slot = slotOf(oldKeys[i]);
                while (values[slot] != null) {
                    slot = (slot + 1) & mask;
                }
                keys[slot] = oldKeys[i];
                values[slot] = oldValues[i];
            }
        }
    }
}
