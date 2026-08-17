package com.gridedge.risk;

/** Outcome of a pre-trade risk check: {@link #APPROVED} or the first limit the order breaks. */
public enum RiskResult {
    APPROVED,
    KILL_SWITCH_ACTIVE,
    MARKET_DATA_UNHEALTHY,
    ORDER_TOO_LARGE,
    PRICE_OUT_OF_BOUNDS,
    TOO_MANY_OPEN_ORDERS,
    POSITION_LIMIT;

    public boolean isApproved() {
        return this == APPROVED;
    }
}
