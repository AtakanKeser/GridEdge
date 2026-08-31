package com.gridedge.exchange;

import com.gridedge.domain.Trade;

/** Receives every trade of every instrument: the exchange's trade feed. */
@FunctionalInterface
public interface TradeListener {

    void onTrade(Trade trade);
}
