package com.gridedge.risk;

/**
 * Tells the risk engine whether the market data of an instrument can be trusted right now.
 * Quoting on a stale or broken view of the book is dangerous, so orders are blocked until it is.
 */
@FunctionalInterface
public interface MarketDataHealth {

    /** Used when there is no market-data feed to watch, e.g. in unit tests. */
    MarketDataHealth ALWAYS_HEALTHY = instrumentId -> true;

    boolean isHealthy(int instrumentId);
}
