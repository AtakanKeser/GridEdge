package com.gridedge.book;

import com.gridedge.domain.Order;

/**
 * Node of the doubly linked list that {@link PriceLevel} uses to queue orders.
 *
 * <p>A node knows both neighbours and the level it is queued in, so once the node of an order is
 * found (the order books keep an {@code orderId → node} index) it can be unlinked in O(1).
 */
final class OrderNode {

    final Order order;
    PriceLevel level; // level this node is queued in, null after removal
    OrderNode prev;   // older order at the same price, towards the head
    OrderNode next;   // newer order at the same price, towards the tail

    OrderNode(Order order) {
        this.order = order;
    }
}
