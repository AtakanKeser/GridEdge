package com.gridedge.strategy;

/**
 * Parameters of the market-making strategy.
 *
 * @param halfSpreadTicks distance of each quote from the fair value, in ticks
 * @param quoteQuantity   size of each quote in MWh
 */
public record StrategyConfig(long halfSpreadTicks, long quoteQuantity) {

    public StrategyConfig {
        if (halfSpreadTicks <= 0 || quoteQuantity <= 0) {
            throw new IllegalArgumentException("half spread and quote quantity must be positive");
        }
    }
}
