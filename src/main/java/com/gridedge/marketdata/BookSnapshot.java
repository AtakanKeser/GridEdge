package com.gridedge.marketdata;

import java.util.List;

/**
 * Full copy of an instrument's order book at one point of its feed.
 *
 * @param instrumentId instrument of the book
 * @param sequence     the book contains every change up to and including this feed sequence
 * @param orders       every resting order in priority order, bids first
 */
public record BookSnapshot(int instrumentId, long sequence, List<SnapshotOrder> orders) {

    public BookSnapshot {
        orders = List.copyOf(orders);
    }
}
