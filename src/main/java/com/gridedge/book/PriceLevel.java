package com.gridedge.book;

import com.gridedge.domain.Order;
import java.util.ArrayList;
import java.util.List;

/**
 * All resting orders at one price, queued in arrival order (FIFO).
 *
 * <p>The queue is a doubly linked list of {@link OrderNode}s:
 * <pre>
 *   head (oldest, trades first) ⇄ ... ⇄ tail (newest, trades last)
 * </pre>
 * Appending at the tail, removing the head after a fill and removing any node in the middle after
 * a cancel are all O(1). The level also keeps the total open quantity so that depth queries never
 * have to walk the list.
 */
final class PriceLevel {

    private final long priceTicks;
    private OrderNode head;
    private OrderNode tail;
    private long totalQuantity; // sum of the remaining quantity of every queued order
    private int orderCount;

    PriceLevel(long priceTicks) {
        this.priceTicks = priceTicks;
    }

    long priceTicks() {
        return priceTicks;
    }

    long totalQuantity() {
        return totalQuantity;
    }

    int orderCount() {
        return orderCount;
    }

    boolean isEmpty() {
        return head == null;
    }

    /** Oldest order at this price (the next one to trade), or {@code null} if the level is empty. */
    OrderNode head() {
        return head;
    }

    /** Queues an order behind every order already waiting at this price. */
    OrderNode append(Order order) {
        OrderNode node = new OrderNode(order);
        node.level = this;
        node.prev = tail;
        if (tail == null) {
            head = node; // first order at this price
        } else {
            tail.next = node;
        }
        tail = node;
        totalQuantity += order.remainingQuantity();
        orderCount++;
        return node;
    }

    /** Unlinks a node from anywhere in the queue in O(1). */
    void remove(OrderNode node) {
        checkQueuedHere(node);
        if (node.prev == null) {
            head = node.next;
        } else {
            node.prev.next = node.next;
        }
        if (node.next == null) {
            tail = node.prev;
        } else {
            node.next.prev = node.prev;
        }
        totalQuantity -= node.order.remainingQuantity();
        orderCount--;
        // Clear the links so a stale node can never corrupt the list again.
        node.prev = null;
        node.next = null;
        node.level = null;
    }

    /** Reduces the open quantity of a queued order (a partial fill); it keeps its place in the queue. */
    void reduce(OrderNode node, long quantity) {
        checkQueuedHere(node);
        node.order.fill(quantity);
        totalQuantity -= quantity;
    }

    /** Orders at this price from oldest to newest. Allocates, so it is meant for snapshots and tests. */
    List<Order> orders() {
        List<Order> orders = new ArrayList<>(orderCount);
        for (OrderNode node = head; node != null; node = node.next) {
            orders.add(node.order);
        }
        return orders;
    }

    private void checkQueuedHere(OrderNode node) {
        if (node.level != this) {
            throw new IllegalArgumentException(node.order + " is not queued at price " + priceTicks);
        }
    }
}
