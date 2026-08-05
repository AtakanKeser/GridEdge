package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class InstrumentTest {

    @Test
    void keepsIdAndSymbol() {
        Instrument instrument = Instrument.of(1, "DK1-2026-10-01-14:00");

        assertEquals(1, instrument.id());
        assertEquals("DK1-2026-10-01-14:00", instrument.symbol());
    }

    @Test
    void rejectsNonPositiveIds() {
        assertThrows(IllegalArgumentException.class, () -> Instrument.of(0, "DK1-2026-10-01-14:00"));
    }

    @Test
    void rejectsBlankSymbols() {
        assertThrows(IllegalArgumentException.class, () -> Instrument.of(1, " "));
    }
}
