package com.gridedge.marketdata;

/** Receives market-data events in feed order. */
@FunctionalInterface
public interface MarketDataListener {

    void onMarketData(MarketDataEvent event);
}
