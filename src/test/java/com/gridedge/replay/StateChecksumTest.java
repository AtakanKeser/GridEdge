package com.gridedge.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class StateChecksumTest {

    @Test
    void emptyChecksumIsTheFnvOffsetBasis() {
        assertEquals(0xcbf29ce484222325L, new StateChecksum().value());
    }

    @Test
    void matchesPrecomputedFnv1aValues() {
        assertEquals(0xa8c7f832281a39c5L, new StateChecksum().add(0).value());
        assertEquals(0x07717980363c8e066L, new StateChecksum().add(1).add(2).value());
    }

    @Test
    void orderOfValuesMatters() {
        assertNotEquals(new StateChecksum().add(1).add(2).value(), new StateChecksum().add(2).add(1).value());
    }

    @Test
    void formatsAsSixteenHexDigits() {
        assertEquals("00000000000000ff", StateChecksum.hex(255));
        assertEquals("cbf29ce484222325", StateChecksum.hex(new StateChecksum().value()));
    }
}
