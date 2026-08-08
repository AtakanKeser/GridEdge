package com.gridedge.book;

import static com.gridedge.book.TestOrders.buy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.Order;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceLevelTest {

    private final PriceLevel level = new PriceLevel(5_000);

    @Test
    void newLevelIsEmpty() {
        assertTrue(level.isEmpty());
        assertNull(level.head());
        assertEquals(0, level.totalQuantity());
        assertEquals(0, level.orderCount());
    }

    @Test
    void keepsOrdersInArrivalOrder() {
        Order first = buy(1, 5_000, 10);
        Order second = buy(2, 5_000, 5);
        Order third = buy(3, 5_000, 1);
        level.append(first);
        level.append(second);
        level.append(third);

        assertSame(first, level.head().order);
        assertEquals(List.of(first, second, third), level.orders());
        assertEquals(16, level.totalQuantity());
        assertEquals(3, level.orderCount());
    }

    @Test
    void removesTheHead() {
        OrderNode first = level.append(buy(1, 5_000, 10));
        level.append(buy(2, 5_000, 5));

        level.remove(first);

        assertEquals(2, level.head().order.orderId());
        assertNull(level.head().prev);
        assertEquals(5, level.totalQuantity());
    }

    @Test
    void removesANodeInTheMiddle() {
        level.append(buy(1, 5_000, 10));
        OrderNode middle = level.append(buy(2, 5_000, 5));
        level.append(buy(3, 5_000, 1));

        level.remove(middle);

        assertEquals(List.of(1L, 3L), orderIds());
        assertEquals(11, level.totalQuantity());
        assertEquals(2, level.orderCount());
    }

    @Test
    void removesTheTail() {
        level.append(buy(1, 5_000, 10));
        OrderNode last = level.append(buy(2, 5_000, 5));

        level.remove(last);
        level.append(buy(3, 5_000, 2)); // the new tail must link to the remaining order

        assertEquals(List.of(1L, 3L), orderIds());
    }

    @Test
    void removingTheLastOrderEmptiesTheLevel() {
        OrderNode only = level.append(buy(1, 5_000, 10));

        level.remove(only);

        assertTrue(level.isEmpty());
        assertEquals(0, level.totalQuantity());
        assertEquals(0, level.orderCount());
    }

    @Test
    void reduceKeepsThePlaceInTheQueue() {
        OrderNode first = level.append(buy(1, 5_000, 10));
        level.append(buy(2, 5_000, 5));

        level.reduce(first, 4);

        assertSame(first, level.head());
        assertEquals(6, first.order.remainingQuantity());
        assertEquals(11, level.totalQuantity());
    }

    @Test
    void refusesNodesFromAnotherLevel() {
        OrderNode node = level.append(buy(1, 5_000, 10));
        level.remove(node);

        assertThrows(IllegalArgumentException.class, () -> level.remove(node));
        assertThrows(IllegalArgumentException.class, () -> new PriceLevel(4_900).reduce(node, 1));
    }

    private List<Long> orderIds() {
        return level.orders().stream().map(Order::orderId).toList();
    }
}
