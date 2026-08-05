package com.gridedge.domain;

import java.math.BigDecimal;

/**
 * Helpers for the integer price representation.
 *
 * <p>Prices are stored as {@code long} ticks instead of {@code double}. With a tick size of €0.01,
 * €50.23 is stored as 5023 ticks. Integer ticks are exact, compare cheaply and can even be used as
 * array indexes. Electricity prices can be negative (for example when there is too much wind or
 * solar power), so negative tick values are perfectly valid.
 */
public final class Prices {

    /** Number of ticks in one euro (tick size = €0.01). */
    public static final long TICKS_PER_EURO = 100;

    /**
     * Marker for "no price", for example the best bid of an empty book. Power prices can be
     * negative, so 0 or -1 cannot be used as a marker.
     */
    public static final long NO_PRICE = Long.MIN_VALUE;

    private Prices() {
    }

    /**
     * Converts a euro amount such as {@code "50.23"} or {@code "-5"} to ticks.
     *
     * @throws ArithmeticException if the amount has more than two decimals
     */
    public static long toTicks(String euros) {
        // movePointRight(2) turns euros into cents; longValueExact rejects sub-cent precision.
        return new BigDecimal(euros).movePointRight(2).longValueExact();
    }

    /** Formats ticks as a euro amount with two decimals, e.g. 5023 becomes "50.23". */
    public static String format(long ticks) {
        if (ticks == NO_PRICE) {
            return "-";
        }
        return BigDecimal.valueOf(ticks, 2).toPlainString();
    }
}
