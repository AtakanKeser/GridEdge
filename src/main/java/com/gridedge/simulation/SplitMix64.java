package com.gridedge.simulation;

/**
 * Tiny, fast pseudo-random number generator (SplitMix64).
 *
 * <p>The algorithm is fully written out here instead of relying on a JDK class, so a seed produces
 * exactly the same numbers on every JVM version. That is what makes simulations reproducible.
 */
public final class SplitMix64 {

    private long state;

    public SplitMix64(long seed) {
        this.state = seed;
    }

    public long nextLong() {
        long z = (state += 0x9E3779B97F4A7C15L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Uniform-enough integer in {@code [0, bound)}; the tiny modulo bias does not matter here. */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive: " + bound);
        }
        return (int) Math.floorMod(nextLong(), (long) bound);
    }

    /** Integer in {@code [min, max]} (both inclusive). */
    public int between(int min, int max) {
        return min + nextInt(max - min + 1);
    }

    /** Returns true with the given probability in percent. */
    public boolean percent(int probability) {
        return nextInt(100) < probability;
    }
}
