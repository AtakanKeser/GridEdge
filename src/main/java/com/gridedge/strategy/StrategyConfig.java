package com.gridedge.strategy;

/**
 * Parameters of the market-making strategy.
 *
 * @param halfSpreadTicks distance of each quote from the fair value, in ticks
 * @param quoteQuantity   size of each quote in MWh
 * @param skewTicksPerMwh how far the fair value moves per MWh of inventory, in ticks
 * @param maxInventory    at this absolute position the strategy only quotes the reducing side
 */
public record StrategyConfig(long halfSpreadTicks, long quoteQuantity, long skewTicksPerMwh, long maxInventory) {

    public StrategyConfig {
        if (halfSpreadTicks <= 0 || quoteQuantity <= 0 || maxInventory <= 0) {
            throw new IllegalArgumentException("half spread, quote quantity and max inventory must be positive");
        }
        if (skewTicksPerMwh < 0) {
            throw new IllegalArgumentException("skew must not be negative");
        }
    }

    /** Settings used by the simulation: ±€0.10 around fair value, 5 MWh quotes, 1 tick of skew per MWh. */
    public static StrategyConfig defaults() {
        return new StrategyConfig(10, 5, 1, 50);
    }
}
