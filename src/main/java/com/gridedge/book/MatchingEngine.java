package com.gridedge.book;

import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import com.gridedge.domain.Trade;
import java.util.Objects;

/**
 * Price-time priority matching for one instrument.
 *
 * <p>An incoming limit order trades against the opposite side of the book for as long as the best
 * opposite price is acceptable to it:
 * <ol>
 *   <li>price priority: the best price trades first (lowest ask for a BUY, highest bid for a SELL);</li>
 *   <li>time priority: at the same price the oldest order trades first;</li>
 *   <li>every trade happens at the price of the resting order;</li>
 *   <li>whatever is left of the incoming order is added to the book.</li>
 * </ol>
 * One thread owns the engine and its book, so no locking is needed.
 */
public final class MatchingEngine {

    private final int instrumentId;
    private final OrderBook book;
    private final IdGenerator tradeIds;
    private final MatchListener listener;

    public MatchingEngine(int instrumentId, OrderBook book, IdGenerator tradeIds, MatchListener listener) {
        this.instrumentId = instrumentId;
        this.book = Objects.requireNonNull(book, "book");
        this.tradeIds = Objects.requireNonNull(tradeIds, "tradeIds");
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public int instrumentId() {
        return instrumentId;
    }

    public OrderBook book() {
        return book;
    }

    /**
     * Matches an incoming limit order against the book and rests whatever is left of it.
     *
     * @throws IllegalArgumentException if the order belongs to another instrument, has no positive
     *                                  quantity, was already filled or reuses an id that is in the book
     */
    public void submit(Order order) {
        validate(order);
        if (book.contains(order.orderId())) {
            throw new IllegalArgumentException("duplicate order id " + order.orderId());
        }
        listener.onOrderAccepted(order);
        match(order);
        if (!order.isFilled()) {
            book.add(order);
            listener.onOrderAdded(order);
        }
    }

    /**
     * Cancels a resting order. The order id index finds the order in O(1), its node is unlinked from
     * the price level in O(1) and the level disappears from the book once it is empty.
     *
     * @return the cancelled order, or {@code null} if no order with this id is resting
     */
    public Order cancel(long orderId) {
        Order canceled = book.remove(orderId);
        if (canceled != null) {
            listener.onOrderCanceled(canceled);
        }
        return canceled;
    }

    /**
     * Modifies a resting order as "cancel + new order": the original leaves the book and the
     * replacement is matched like any incoming order. The replacement therefore loses the time
     * priority of the original and trades immediately if its new price crosses the book.
     *
     * @return {@code false} if no order with {@code orderId} is resting; nothing changes then
     * @throws IllegalArgumentException if the replacement changes the side or the owner, or is invalid
     */
    public boolean modify(long orderId, Order replacement) {
        Order original = book.find(orderId);
        if (original == null) {
            return false;
        }
        if (replacement.side() != original.side() || replacement.traderId() != original.traderId()) {
            throw new IllegalArgumentException("a modify cannot change the side or the owner of " + original);
        }
        validate(replacement);
        if (replacement.orderId() != orderId && book.contains(replacement.orderId())) {
            throw new IllegalArgumentException("duplicate order id " + replacement.orderId());
        }
        cancel(orderId);
        submit(replacement);
        return true;
    }

    private void match(Order incoming) {
        Side restingSide = incoming.side().opposite();
        while (!incoming.isFilled()) {
            Order resting = book.bestOrder(restingSide);
            if (resting == null || !incoming.acceptsPrice(resting.priceTicks())) {
                return; // no liquidity left at a price the incoming order accepts
            }
            long quantity = Math.min(incoming.remainingQuantity(), resting.remainingQuantity());
            incoming.fill(quantity);
            book.reduce(resting.orderId(), quantity); // leaves the book once completely filled
            listener.onTrade(newTrade(incoming, resting, quantity), incoming, resting);
        }
    }

    private Trade newTrade(Order incoming, Order resting, long quantity) {
        boolean incomingBuys = incoming.side() == Side.BUY;
        long buyOrderId = incomingBuys ? incoming.orderId() : resting.orderId();
        long sellOrderId = incomingBuys ? resting.orderId() : incoming.orderId();
        return new Trade(tradeIds.next(), instrumentId, buyOrderId, sellOrderId,
                incoming.side(), resting.priceTicks(), quantity);
    }

    private void validate(Order order) {
        if (order.instrumentId() != instrumentId) {
            throw new IllegalArgumentException("order for instrument " + order.instrumentId()
                    + " sent to the engine of instrument " + instrumentId);
        }
        if (order.quantity() <= 0) {
            throw new IllegalArgumentException("order quantity must be positive: " + order);
        }
        if (order.remainingQuantity() != order.quantity()) {
            throw new IllegalArgumentException("only new, unfilled orders can be submitted: " + order);
        }
    }
}
