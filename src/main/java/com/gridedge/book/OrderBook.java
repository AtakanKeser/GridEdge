package com.gridedge.book;

import com.gridedge.domain.Order;

/**
 * The resting orders of one instrument, split into a BUY side (bids) and a SELL side (asks).
 *
 * <p>Implementations keep price-time priority: {@link #bestOrder} returns the oldest order at the
 * best price, where the best bid is the highest BUY price and the best ask the lowest SELL price.
 * Order books are not thread-safe; each book is owned by a single thread.
 */
public interface OrderBook extends BookView {

    /**
     * Adds an order at the back of the queue for its price.
     *
     * @throws IllegalArgumentException if the order id is already in the book or the order has no
     *                                  remaining quantity
     */
    void add(Order order);

    /** Removes an order by id. Returns the removed order, or {@code null} if the id is unknown. */
    Order remove(long orderId);

    /**
     * Reduces the remaining quantity of a resting order, e.g. after a partial fill. The order keeps
     * its time priority, and it leaves the book once nothing is left.
     *
     * @throws IllegalArgumentException if the id is unknown or the quantity is not valid
     */
    void reduce(long orderId, long quantity);
}
