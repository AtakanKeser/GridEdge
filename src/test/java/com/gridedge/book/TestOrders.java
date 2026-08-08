package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Side;

/** Short factory methods for the orders used in the book tests. */
final class TestOrders {

    static final int INSTRUMENT_ID = 1;
    static final int TRADER_ID = 7;

    private TestOrders() {
    }

    static Order buy(long orderId, long priceTicks, long quantity) {
        return new Order(orderId, TRADER_ID, orderId, INSTRUMENT_ID, Side.BUY, priceTicks, quantity);
    }

    static Order sell(long orderId, long priceTicks, long quantity) {
        return new Order(orderId, TRADER_ID, orderId, INSTRUMENT_ID, Side.SELL, priceTicks, quantity);
    }
}
