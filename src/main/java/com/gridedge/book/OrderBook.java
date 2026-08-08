package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import java.util.List;

/**
 * The resting orders of one instrument, split into a BUY side (bids) and a SELL side (asks).
 *
 * <p>Implementations keep price-time priority: {@link #bestOrder(Side)} returns the oldest order at
 * the best price, where the best bid is the highest BUY price and the best ask the lowest SELL
 * price. Order books are not thread-safe; each book is owned by a single thread.
 */
public interface OrderBook {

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

    /** Returns the resting order with this id, or {@code null}. */
    Order find(long orderId);

    default boolean contains(long orderId) {
        return find(orderId) != null;
    }

    /** The oldest order at the best price of a side, or {@code null} if the side is empty. */
    Order bestOrder(Side side);

    /** Best price of a side, or {@link Prices#NO_PRICE} if the side is empty. */
    long bestPrice(Side side);

    default long bestBid() {
        return bestPrice(Side.BUY);
    }

    default long bestAsk() {
        return bestPrice(Side.SELL);
    }

    /** Total remaining quantity resting at a price on a side, 0 if there is none. */
    long quantityAt(Side side, long priceTicks);

    /** Number of distinct prices that have resting orders on a side. */
    int levelCount(Side side);

    /** Number of resting orders on both sides. */
    int orderCount();

    default boolean isEmpty() {
        return orderCount() == 0;
    }

    /** Up to {@code maxLevels} price levels of a side, best price first. */
    List<BookLevel> levels(Side side, int maxLevels);

    /** Every resting order of a side in priority order: best price first, then oldest first. */
    List<Order> orders(Side side);
}
