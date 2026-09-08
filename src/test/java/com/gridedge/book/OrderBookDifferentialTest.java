package com.gridedge.book;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import com.gridedge.simulation.SplitMix64;
import com.gridedge.testutil.Books;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Runs the same random operations against both book implementations and checks after every step
 * that they answer every query identically.
 */
class OrderBookDifferentialTest {

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4, 5})
    void treeMapAndPriceLadderAlwaysAgree(long seed) {
        OrderBook tree = new TreeMapOrderBook();
        OrderBook ladder = new PriceLadderOrderBook();
        SplitMix64 random = new SplitMix64(seed);
        List<Long> ids = new ArrayList<>();
        long nextId = 1;

        for (int step = 0; step < 20_000; step++) {
            int action = random.nextInt(10);
            if (action < 5 || ids.isEmpty()) {
                Side side = random.nextInt(2) == 0 ? Side.BUY : Side.SELL;
                long price = 5_000 + random.between(-300, 300);
                long quantity = random.between(1, 20);
                // Separate objects: a book changes the remaining quantity of its orders.
                tree.add(new Order(nextId, 1, nextId, 1, side, price, quantity));
                ladder.add(new Order(nextId, 1, nextId, 1, side, price, quantity));
                ids.add(nextId++);
            } else if (action < 8) {
                long id = ids.remove(random.nextInt(ids.size()));
                assertEquals(tree.remove(id).orderId(), ladder.remove(id).orderId());
            } else {
                int index = random.nextInt(ids.size());
                long id = ids.get(index);
                long remaining = tree.find(id).remainingQuantity();
                long quantity = random.between(1, (int) remaining);
                tree.reduce(id, quantity);
                ladder.reduce(id, quantity);
                if (quantity == remaining) {
                    ids.remove(index); // fully filled orders leave the book
                }
            }
            assertSameAnswers(tree, ladder);
        }
        assertEquals(Books.contents(tree), Books.contents(ladder));
    }

    private static void assertSameAnswers(OrderBook expected, OrderBook actual) {
        assertEquals(expected.orderCount(), actual.orderCount());
        for (Side side : Side.values()) {
            assertEquals(expected.bestPrice(side), actual.bestPrice(side));
            assertEquals(idOf(expected.bestOrder(side)), idOf(actual.bestOrder(side)));
            assertEquals(expected.levelCount(side), actual.levelCount(side));
            assertEquals(expected.levels(side, 5), actual.levels(side, 5));
        }
    }

    private static long idOf(Order order) {
        return order == null ? 0 : order.orderId();
    }
}
