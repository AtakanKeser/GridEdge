package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PricesTest {

    @Test
    void convertsEurosToTicks() {
        assertEquals(5023, Prices.toTicks("50.23"));
        assertEquals(4980, Prices.toTicks("49.80"));
        assertEquals(5000, Prices.toTicks("50"));
        assertEquals(0, Prices.toTicks("0.00"));
    }

    @Test
    void supportsNegativeElectricityPrices() {
        assertEquals(-500, Prices.toTicks("-5.00"));
        assertEquals(-1, Prices.toTicks("-0.01"));
    }

    @Test
    void rejectsSubCentPrecision() {
        assertThrows(ArithmeticException.class, () -> Prices.toTicks("50.235"));
    }

    @Test
    void formatsTicksAsEuros() {
        assertEquals("50.23", Prices.format(5023));
        assertEquals("5.00", Prices.format(500));
        assertEquals("-0.05", Prices.format(-5));
        assertEquals("-", Prices.format(Prices.NO_PRICE));
    }

    @Test
    void formatAndParseRoundTrip() {
        for (long ticks : new long[] {-50_000, -1, 0, 1, 4_980, 400_000}) {
            assertEquals(ticks, Prices.toTicks(Prices.format(ticks)));
        }
    }

    @Test
    void exchangeLimitsIncludeNegativePrices() {
        assertTrue(Prices.isWithinExchangeLimits(Prices.toTicks("-500.00")));
        assertTrue(Prices.isWithinExchangeLimits(Prices.toTicks("-12.34")));
        assertTrue(Prices.isWithinExchangeLimits(Prices.toTicks("4000.00")));
        assertFalse(Prices.isWithinExchangeLimits(Prices.toTicks("-500.01")));
        assertFalse(Prices.isWithinExchangeLimits(Prices.toTicks("4000.01")));
    }
}
