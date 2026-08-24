package com.gridedge.marketdata;

/** Kind of a market-by-order event. */
public enum MarketDataType {
    /** A new order rests in the book. */
    ADD,
    /** The remaining quantity of a resting order went down (partial fill); it keeps its priority. */
    MODIFY,
    /** An order left the book because it was filled or cancelled. */
    DELETE,
    /** A trade happened. Informational only: the book change is sent as MODIFY or DELETE. */
    TRADE
}
