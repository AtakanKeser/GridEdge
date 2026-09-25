package com.gridedge.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.simulation.SplitMix64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LongHashMapTest {

    private final LongHashMap<String> map = new LongHashMap<>();

    @Test
    void storesAndFindsValues() {
        assertNull(map.put(1_000_000_001L, "a"));
        assertNull(map.put(-7, "b"));

        assertEquals("a", map.get(1_000_000_001L));
        assertEquals("b", map.get(-7));
        assertNull(map.get(42));
        assertEquals(2, map.size());
        assertTrue(map.containsKey(-7));
    }

    @Test
    void putReplacesAndReturnsThePreviousValue() {
        map.put(5, "old");

        assertEquals("old", map.put(5, "new"));

        assertEquals("new", map.get(5));
        assertEquals(1, map.size());
    }

    @Test
    void removeReturnsTheValueAndForgetsTheKey() {
        map.put(5, "five");

        assertEquals("five", map.remove(5));
        assertNull(map.remove(5));
        assertFalse(map.containsKey(5));
        assertTrue(map.isEmpty());
    }

    @Test
    void growsWellBeyondItsInitialCapacity() {
        for (long key = 1; key <= 100_000; key++) {
            map.put(key, "v" + key);
        }

        assertEquals(100_000, map.size());
        for (long key = 1; key <= 100_000; key++) {
            assertEquals("v" + key, map.get(key));
        }
    }

    @Test
    void entriesBehindARemovedOneStayReachable() {
        // Many keys in a small table produce long probe runs; removing from the middle of a run
        // must not cut off the entries after it.
        for (long key = 0; key < 8; key++) {
            map.put(key * 16, "k" + key);
        }
        map.remove(32);
        map.remove(0);

        for (long key = 1; key < 8; key++) {
            if (key != 2) {
                assertEquals("k" + key, map.get(key * 16), "key " + key * 16);
            }
        }
    }

    @Test
    void refusesNullValues() {
        assertThrows(NullPointerException.class, () -> map.put(1, null));
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3})
    void behavesExactlyLikeAHashMapUnderRandomOperations(long seed) {
        SplitMix64 random = new SplitMix64(seed);
        Map<Long, String> expected = new HashMap<>();
        for (int step = 0; step < 200_000; step++) {
            long key = random.nextInt(5_000) - 2_500; // small key space: many hits and collisions
            switch (random.nextInt(3)) {
                case 0 -> assertEquals(expected.put(key, "v" + step), map.put(key, "v" + step));
                case 1 -> assertEquals(expected.remove(key), map.remove(key));
                default -> assertEquals(expected.get(key), map.get(key));
            }
            assertEquals(expected.size(), map.size());
        }
        expected.forEach((key, value) -> assertEquals(value, map.get(key)));
    }
}
