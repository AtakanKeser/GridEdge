package com.gridedge.risk;

import com.gridedge.domain.Prices;

/**
 * Pre-trade limits, checked for every new order before it leaves the trading system.
 *
 * @param maxOrderQuantity largest quantity of a single order in MWh
 * @param maxPosition      largest absolute position per instrument in MWh (long or short)
 * @param maxOpenOrders    largest number of open orders per instrument
 * @param minPriceTicks    lowest limit price we are willing to use
 * @param maxPriceTicks    highest limit price we are willing to use
 */
public record RiskLimits(
        long maxOrderQuantity,
        long maxPosition,
        int maxOpenOrders,
        long minPriceTicks,
        long maxPriceTicks) {

    public RiskLimits {
        if (maxOrderQuantity <= 0 || maxPosition <= 0 || maxOpenOrders <= 0) {
            throw new IllegalArgumentException("risk limits must be positive");
        }
        if (minPriceTicks > maxPriceTicks) {
            throw new IllegalArgumentException("minPriceTicks must not be above maxPriceTicks");
        }
    }

    /** Limits used by the simulation: 50 MWh per order, ±100 MWh position, 10 open orders. */
    public static RiskLimits defaults() {
        return new RiskLimits(50, 100, 10, Prices.MIN_PRICE_TICKS, Prices.MAX_PRICE_TICKS);
    }
}
