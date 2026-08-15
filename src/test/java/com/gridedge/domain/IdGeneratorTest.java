package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class IdGeneratorTest {

    @Test
    void handsOutIncreasingIds() {
        IdGenerator ids = new IdGenerator(10);

        assertEquals(10, ids.next());
        assertEquals(11, ids.next());
    }

    @Test
    void eachInstrumentHasItsOwnRange() {
        assertEquals(1_000_000_001L, IdGenerator.forInstrument(1).next());
        assertEquals(3_000_000_001L, IdGenerator.forInstrument(3).next());
    }
}
