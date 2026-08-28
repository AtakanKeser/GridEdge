package com.gridedge.strategy;

import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;

/** One of the strategy's live quotes, updated from its execution reports. */
public final class Quote {

    private final long clientOrderId;
    private final Side side;
    private final long priceTicks;
    private long orderId; // exchange order id, 0 until the exchange acknowledged the quote
    private long remainingQuantity;

    Quote(long clientOrderId, Side side, long priceTicks, long quantity) {
        this.clientOrderId = clientOrderId;
        this.side = side;
        this.priceTicks = priceTicks;
        this.remainingQuantity = quantity;
    }

    public long clientOrderId() {
        return clientOrderId;
    }

    public Side side() {
        return side;
    }

    public long priceTicks() {
        return priceTicks;
    }

    public long orderId() {
        return orderId;
    }

    public long remainingQuantity() {
        return remainingQuantity;
    }

    void acknowledged(long exchangeOrderId) {
        this.orderId = exchangeOrderId;
    }

    void partiallyFilled(long leavesQuantity) {
        this.remainingQuantity = leavesQuantity;
    }

    @Override
    public String toString() {
        return side + " " + remainingQuantity + " @ " + Prices.format(priceTicks);
    }
}
