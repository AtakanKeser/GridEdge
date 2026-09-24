package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import java.util.List;

/**
 * Read-only view of an order book. Strategies, reports and snapshots only get this view, so they
 * cannot change the book by accident.
 */
public interface BookView {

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

    /**
     * The next price with resting orders behind {@code priceTicks} on a side - lower for bids,
     * higher for asks - or {@link Prices#NO_PRICE} if there is none. With {@link #bestPrice} it
     * walks the price levels one by one without allocating anything.
     */
    long nextPrice(Side side, long priceTicks);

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
