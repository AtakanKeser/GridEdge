package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Trade;
import java.util.ArrayList;
import java.util.List;

/** Collects everything the matching engine reports so tests can assert on it. */
final class RecordingMatchListener implements MatchListener {

    final List<Trade> trades = new ArrayList<>();
    final List<Order> added = new ArrayList<>();
    final List<Order> canceled = new ArrayList<>();

    @Override
    public void onTrade(Trade trade, Order aggressor, Order resting) {
        trades.add(trade);
    }

    @Override
    public void onOrderAdded(Order order) {
        added.add(order);
    }

    @Override
    public void onOrderCanceled(Order order) {
        canceled.add(order);
    }
}
