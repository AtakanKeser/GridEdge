package com.gridedge.domain;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Objects;

/**
 * A power contract: delivery of electricity in one bidding zone during one delivery period.
 *
 * <p>Examples:
 * <ul>
 *   <li>{@code DK1-2026-10-01-14:00} - DK1, 1 October 2026, 14:00-15:00 local time (hourly);</li>
 *   <li>{@code DE-2026-10-01-14:15-QH} - Germany, 14:15-14:30 (quarter-hourly).</li>
 * </ul>
 * The numeric {@code id} is what the engine uses internally (map keys, binary messages); the symbol
 * is for humans.
 */
public record Instrument(int id, BiddingZone zone, LocalDateTime deliveryStart, ContractType type) {

    private static final DateTimeFormatter SYMBOL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH:mm");

    public Instrument {
        if (id <= 0) {
            throw new IllegalArgumentException("instrument id must be positive: " + id);
        }
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(deliveryStart, "deliveryStart");
        Objects.requireNonNull(type, "type");
        if (!type.isValidStart(deliveryStart)) {
            throw new IllegalArgumentException(type + " contracts cannot start at " + deliveryStart);
        }
    }

    public static Instrument hourly(int id, BiddingZone zone, LocalDateTime deliveryStart) {
        return new Instrument(id, zone, deliveryStart, ContractType.HOURLY);
    }

    public static Instrument quarterHourly(int id, BiddingZone zone, LocalDateTime deliveryStart) {
        return new Instrument(id, zone, deliveryStart, ContractType.QUARTER_HOURLY);
    }

    /**
     * Parses a symbol such as {@code DK1-2026-10-01-14:00} or {@code DE-2026-10-01-14:15-QH}.
     *
     * @throws IllegalArgumentException if the symbol is not valid
     */
    public static Instrument of(int id, String symbol) {
        ContractType type = symbol.endsWith(ContractType.QUARTER_HOURLY.symbolSuffix())
                ? ContractType.QUARTER_HOURLY
                : ContractType.HOURLY;
        String zoneAndStart = symbol.substring(0, symbol.length() - type.symbolSuffix().length());
        int dash = zoneAndStart.indexOf('-');
        if (dash < 0) {
            throw new IllegalArgumentException("invalid instrument symbol: '" + symbol + "'");
        }
        try {
            BiddingZone zone = BiddingZone.valueOf(zoneAndStart.substring(0, dash));
            LocalDateTime start = LocalDateTime.parse(zoneAndStart.substring(dash + 1), SYMBOL_TIME);
            return new Instrument(id, zone, start, type);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("invalid delivery time in symbol: '" + symbol + "'", e);
        }
    }

    /** Human readable name, e.g. {@code DK1-2026-10-01-14:00}. */
    public String symbol() {
        return zone + "-" + SYMBOL_TIME.format(deliveryStart) + type.symbolSuffix();
    }

    /** End of the delivery period (exclusive). */
    public LocalDateTime deliveryEnd() {
        return deliveryStart.plus(type.duration());
    }

    @Override
    public String toString() {
        return symbol();
    }
}
