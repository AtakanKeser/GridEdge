package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OrderTest {

    private static Order order(Side side, long priceTicks, long quantity) {
        return new Order(1, 7, 100, 1, side, priceTicks, quantity);
    }

    @Test
    void startsWithTheFullQuantityOpen() {
        Order order = order(Side.BUY, 4_980, 10);

        assertEquals(10, order.remainingQuantity());
        assertEquals(0, order.filledQuantity());
        assertFalse(order.isFilled());
    }

    @Test
    void partialAndFullFillsReduceTheRemainingQuantity() {
        Order order = order(Side.SELL, 5_000, 10);

        order.fill(4);
        assertEquals(6, order.remainingQuantity());
        assertEquals(4, order.filledQuantity());

        order.fill(6);
        assertTrue(order.isFilled());
    }

    @Test
    void rejectsFillsLargerThanTheRemainingQuantity() {
        Order order = order(Side.BUY, 5_000, 5);

        assertThrows(IllegalArgumentException.class, () -> order.fill(6));
        assertThrows(IllegalArgumentException.class, () -> order.fill(0));
        assertEquals(5, order.remainingQuantity());
    }

    @Test
    void buyAcceptsPricesUpToItsLimit() {
        Order buy = order(Side.BUY, 5_000, 1);

        assertTrue(buy.acceptsPrice(4_999));
        assertTrue(buy.acceptsPrice(5_000));
        assertFalse(buy.acceptsPrice(5_001));
    }

    @Test
    void sellAcceptsPricesDownToItsLimit() {
        Order sell = order(Side.SELL, -500, 1);

        assertTrue(sell.acceptsPrice(-499));
        assertTrue(sell.acceptsPrice(-500));
        assertFalse(sell.acceptsPrice(-501));
    }
}
