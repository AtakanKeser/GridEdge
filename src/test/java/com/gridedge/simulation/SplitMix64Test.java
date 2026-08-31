package com.gridedge.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SplitMix64Test {

    @Test
    void matchesTheReferenceImplementation() {
        SplitMix64 random = new SplitMix64(0);

        assertEquals(0xE220A8397B1DCDAFL, random.nextLong());
        assertEquals(0x6E789E6AA1B965F4L, random.nextLong());
        assertEquals(0x06C45D188009454FL, random.nextLong());
    }

    @Test
    void sameSeedGivesTheSameSequence() {
        SplitMix64 first = new SplitMix64(42);
        SplitMix64 second = new SplitMix64(42);

        for (int i = 0; i < 1_000; i++) {
            assertEquals(first.nextLong(), second.nextLong());
        }
    }

    @Test
    void boundedValuesStayInRange() {
        SplitMix64 random = new SplitMix64(7);

        for (int i = 0; i < 10_000; i++) {
            int value = random.between(-3, 3);
            assertTrue(value >= -3 && value <= 3, "out of range: " + value);
            assertTrue(random.nextInt(5) < 5);
        }
        assertThrows(IllegalArgumentException.class, () -> random.nextInt(0));
    }
}
