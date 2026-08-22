package com.gridedge.domain;

import java.time.Duration;
import java.time.LocalDateTime;

/** Length of the delivery period of a power contract. */
public enum ContractType {
    /** One hour of delivery, starting on a full hour. */
    HOURLY(Duration.ofHours(1), ""),
    /** Fifteen minutes of delivery, starting at :00, :15, :30 or :45. */
    QUARTER_HOURLY(Duration.ofMinutes(15), "-QH");

    private final Duration duration;
    private final String symbolSuffix;

    ContractType(Duration duration, String symbolSuffix) {
        this.duration = duration;
        this.symbolSuffix = symbolSuffix;
    }

    public Duration duration() {
        return duration;
    }

    /** Text appended to the symbol, e.g. "-QH" for quarter-hours. */
    public String symbolSuffix() {
        return symbolSuffix;
    }

    /** Returns true if a delivery period of this type may start at {@code start}. */
    public boolean isValidStart(LocalDateTime start) {
        boolean wholeMinute = start.getSecond() == 0 && start.getNano() == 0;
        return wholeMinute && start.getMinute() % duration.toMinutes() == 0;
    }
}
