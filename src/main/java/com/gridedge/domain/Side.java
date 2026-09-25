package com.gridedge.domain;

/** Direction of an order. A BUY order trades against resting SELL orders and vice versa. */
public enum Side {
    BUY,
    SELL;

    /** Returns the side this side trades against. */
    public Side opposite() {
        return this == BUY ? SELL : BUY;
    }

    /** True if {@code price} is a better price than {@code other} for resting orders of this side. */
    public boolean isBetter(long price, long other) {
        return this == BUY ? price > other : price < other;
    }
}
