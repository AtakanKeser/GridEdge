package com.gridedge.book;

import static com.gridedge.book.TestOrders.buy;
import static com.gridedge.book.TestOrders.sell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Behaviour every {@link OrderBook} implementation must have. Each implementation gets a small
 * subclass that only says how to create the book, so all of them run the exact same tests.
 */
abstract class OrderBookContractTest {

    protected OrderBook book;

    protected abstract OrderBook createBook();

    @BeforeEach
    void createEmptyBook() {
        book = createBook();
    }

    @Test
    void emptyBookHasNoBestPrices() {
        assertTrue(book.isEmpty());
        assertEquals(Prices.NO_PRICE, book.bestBid());
        assertEquals(Prices.NO_PRICE, book.bestAsk());
        assertNull(book.bestOrder(Side.BUY));
        assertNull(book.bestOrder(Side.SELL));
    }

    @Test
    void bestBidIsTheHighestBuyPrice() {
        book.add(buy(1, 4_980, 10));
        book.add(buy(2, 4_990, 10));
        book.add(buy(3, 4_970, 10));

        assertEquals(4_990, book.bestBid());
        assertEquals(2, book.bestOrder(Side.BUY).orderId());
    }

    @Test
    void bestAskIsTheLowestSellPrice() {
        book.add(sell(1, 5_020, 10));
        book.add(sell(2, 5_000, 10));
        book.add(sell(3, 5_010, 10));

        assertEquals(5_000, book.bestAsk());
        assertEquals(2, book.bestOrder(Side.SELL).orderId());
    }

    @Test
    void ordersNegativePricesCorrectly() {
        book.add(buy(1, -500, 1));
        book.add(buy(2, -100, 1));
        book.add(sell(3, -50, 1));
        book.add(sell(4, 20, 1));

        assertEquals(-100, book.bestBid());
        assertEquals(-50, book.bestAsk());
    }

    @Test
    void bestOrderIsTheOldestAtTheBestPrice() {
        Order first = sell(1, 5_000, 3);
        book.add(first);
        book.add(sell(2, 5_000, 7));

        assertSame(first, book.bestOrder(Side.SELL));
    }

    @Test
    void aggregatesQuantityPerPriceLevel() {
        book.add(buy(1, 4_990, 10));
        book.add(buy(2, 4_990, 5));
        book.add(buy(3, 4_980, 1));

        assertEquals(15, book.quantityAt(Side.BUY, 4_990));
        assertEquals(1, book.quantityAt(Side.BUY, 4_980));
        assertEquals(0, book.quantityAt(Side.BUY, 4_000));
        assertEquals(0, book.quantityAt(Side.SELL, 4_990));
        assertEquals(2, book.levelCount(Side.BUY));
        assertEquals(3, book.orderCount());
    }

    @Test
    void levelsAreReturnedBestFirstAndLimitedToTheRequestedDepth() {
        book.add(sell(1, 5_020, 1));
        book.add(sell(2, 5_000, 2));
        book.add(sell(3, 5_000, 3));
        book.add(sell(4, 5_010, 4));

        assertEquals(List.of(new BookLevel(5_000, 5, 2), new BookLevel(5_010, 4, 1)), book.levels(Side.SELL, 2));
        assertEquals(3, book.levels(Side.SELL, 10).size());
        assertTrue(book.levels(Side.BUY, 10).isEmpty());
    }

    @Test
    void nextPriceWalksTheLevelsFromBestToWorst() {
        book.add(buy(1, 4_990, 1));
        book.add(buy(2, 4_950, 1));
        book.add(buy(3, -100, 1));
        book.add(sell(4, 5_000, 1));
        book.add(sell(5, 5_020, 1));

        assertEquals(4_950, book.nextPrice(Side.BUY, 4_990));
        assertEquals(-100, book.nextPrice(Side.BUY, 4_950));
        assertEquals(Prices.NO_PRICE, book.nextPrice(Side.BUY, -100));
        assertEquals(5_020, book.nextPrice(Side.SELL, 5_000));
        assertEquals(Prices.NO_PRICE, book.nextPrice(Side.SELL, 5_020));
        assertEquals(4_950, book.nextPrice(Side.BUY, 4_980)); // works from a price without a level too
    }

    @Test
    void ordersAreListedInPriceTimePriority() {
        book.add(buy(1, 4_980, 1));
        book.add(buy(2, 4_990, 1));
        book.add(buy(3, 4_980, 1));
        book.add(buy(4, 4_990, 1));

        assertEquals(List.of(2L, 4L, 1L, 3L), book.orders(Side.BUY).stream().map(Order::orderId).toList());
    }

    @Test
    void removeUnlinksTheOrderAndDropsEmptyLevels() {
        book.add(sell(1, 5_000, 10));
        book.add(sell(2, 5_010, 10));

        Order removed = book.remove(1);

        assertEquals(1, removed.orderId());
        assertFalse(book.contains(1));
        assertEquals(5_010, book.bestAsk());
        assertEquals(1, book.levelCount(Side.SELL));
        assertEquals(1, book.orderCount());
    }

    @Test
    void removingTheLastOrderOfASideEmptiesIt() {
        book.add(buy(1, 4_990, 10));

        book.remove(1);

        assertEquals(Prices.NO_PRICE, book.bestBid());
        assertEquals(0, book.levelCount(Side.BUY));
        assertTrue(book.isEmpty());
    }

    @Test
    void removeFromTheMiddleKeepsTheQueueOrder() {
        book.add(buy(1, 4_990, 1));
        book.add(buy(2, 4_990, 1));
        book.add(buy(3, 4_990, 1));

        book.remove(2);

        assertEquals(List.of(1L, 3L), book.orders(Side.BUY).stream().map(Order::orderId).toList());
        assertEquals(2, book.quantityAt(Side.BUY, 4_990));
    }

    @Test
    void removingAnUnknownOrderReturnsNull() {
        assertNull(book.remove(42));
    }

    @Test
    void reduceKeepsTimePriority() {
        book.add(sell(1, 5_000, 10));
        book.add(sell(2, 5_000, 10));

        book.reduce(1, 4);

        assertEquals(1, book.bestOrder(Side.SELL).orderId());
        assertEquals(6, book.find(1).remainingQuantity());
        assertEquals(16, book.quantityAt(Side.SELL, 5_000));
    }

    @Test
    void reducingToZeroRemovesTheOrder() {
        book.add(sell(1, 5_000, 10));
        book.add(sell(2, 5_010, 10));

        book.reduce(1, 10);

        assertFalse(book.contains(1));
        assertEquals(5_010, book.bestAsk());
        assertEquals(1, book.orderCount());
    }

    @Test
    void reduceRejectsUnknownOrdersAndInvalidQuantities() {
        book.add(sell(1, 5_000, 10));

        assertThrows(IllegalArgumentException.class, () -> book.reduce(99, 1));
        assertThrows(IllegalArgumentException.class, () -> book.reduce(1, 11));
        assertEquals(10, book.quantityAt(Side.SELL, 5_000));
    }

    @Test
    void rejectsDuplicateOrderIds() {
        book.add(buy(1, 4_990, 10));

        assertThrows(IllegalArgumentException.class, () -> book.add(sell(1, 5_000, 10)));
        assertEquals(1, book.orderCount());
        assertEquals(Prices.NO_PRICE, book.bestAsk());
    }

    @Test
    void rejectsOrdersWithoutOpenQuantity() {
        assertThrows(IllegalArgumentException.class, () -> book.add(buy(1, 4_990, 0)));
        assertTrue(book.isEmpty());
    }

    @Test
    void findsRestingOrdersById() {
        Order order = buy(1, 4_990, 10);
        book.add(order);

        assertSame(order, book.find(1));
        assertTrue(book.contains(1));
        assertNull(book.find(2));
    }
}
