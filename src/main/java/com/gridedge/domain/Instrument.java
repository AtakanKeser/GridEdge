package com.gridedge.domain;

import java.util.Objects;

/**
 * A tradable contract.
 *
 * <p>The numeric {@code id} is what the engine uses internally (map keys, binary messages); the
 * {@code symbol}, e.g. {@code DK1-2026-10-01-14:00}, is for humans.
 */
public record Instrument(int id, String symbol) {

    public Instrument {
        if (id <= 0) {
            throw new IllegalArgumentException("instrument id must be positive: " + id);
        }
        Objects.requireNonNull(symbol, "symbol");
        if (symbol.isBlank()) {
            throw new IllegalArgumentException("symbol must not be blank");
        }
    }

    public static Instrument of(int id, String symbol) {
        return new Instrument(id, symbol);
    }
}
