package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Trade;

/**
 * Callbacks from the {@link MatchingEngine}.
 *
 * <p>They run synchronously while an order is processed, always after the book and the orders were
 * updated, so a listener always sees consistent state. Every method does nothing by default.
 */
public interface MatchListener {

    /** Listener that ignores every event. */
    MatchListener NONE = new MatchListener() {
    };

    /** The engine validated an incoming order and is about to match it. */
    default void onOrderAccepted(Order order) {
    }

    /** An incoming order traded with a resting order. Both orders already include this fill. */
    default void onTrade(Trade trade, Order aggressor, Order resting) {
    }

    /** The unfilled part of an incoming order now rests in the book. */
    default void onOrderAdded(Order order) {
    }

    /** A resting order was cancelled and has left the book. */
    default void onOrderCanceled(Order order) {
    }
}
