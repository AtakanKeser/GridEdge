package com.gridedge.marketdata;

import com.gridedge.domain.Side;

/** One resting order inside a {@link BookSnapshot}. */
public record SnapshotOrder(long orderId, Side side, long priceTicks, long quantity) {
}
