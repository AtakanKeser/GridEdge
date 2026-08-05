package com.gridedge.domain;

import java.util.Objects;

/**
 * A limit order for one instrument.
 *
 * <p>Every field is fixed when the order is created except {@code remainingQuantity}, which goes
 * down each time the order is (partially) filled. Quantities are whole MWh, prices are ticks.
 */
public final class Order {

    private final long orderId;       // assigned by the exchange
    private final int traderId;       // owner of the order
    private final long clientOrderId; // chosen by the owner and echoed back in execution reports
    private final int instrumentId;
    private final Side side;
    private final long priceTicks;    // limit price
    private final long quantity;      // original quantity
    private long remainingQuantity;   // quantity that is still open

    public Order(long orderId, int traderId, long clientOrderId, int instrumentId,
                 Side side, long priceTicks, long quantity) {
        this.orderId = orderId;
        this.traderId = traderId;
        this.clientOrderId = clientOrderId;
        this.instrumentId = instrumentId;
        this.side = Objects.requireNonNull(side, "side");
        this.priceTicks = priceTicks;
        this.quantity = quantity;
        this.remainingQuantity = quantity;
    }

    public long orderId() {
        return orderId;
    }

    public int traderId() {
        return traderId;
    }

    public long clientOrderId() {
        return clientOrderId;
    }

    public int instrumentId() {
        return instrumentId;
    }

    public Side side() {
        return side;
    }

    public long priceTicks() {
        return priceTicks;
    }

    public long quantity() {
        return quantity;
    }

    public long remainingQuantity() {
        return remainingQuantity;
    }

    public long filledQuantity() {
        return quantity - remainingQuantity;
    }

    public boolean isFilled() {
        return remainingQuantity == 0;
    }

    /**
     * Returns true if this order is willing to trade at the given price: a BUY accepts any price up
     * to its limit, a SELL accepts any price down to its limit.
     */
    public boolean acceptsPrice(long tradePriceTicks) {
        return side == Side.BUY ? tradePriceTicks <= priceTicks : tradePriceTicks >= priceTicks;
    }

    /** Records that {@code fillQuantity} MWh of this order traded. */
    public void fill(long fillQuantity) {
        if (fillQuantity <= 0 || fillQuantity > remainingQuantity) {
            throw new IllegalArgumentException("invalid fill quantity " + fillQuantity + " for " + this);
        }
        remainingQuantity -= fillQuantity;
    }

    @Override
    public String toString() {
        return "Order{id=" + orderId + ", trader=" + traderId + ", " + side + " " + remainingQuantity
                + "/" + quantity + " MWh @ " + Prices.format(priceTicks) + "}";
    }
}
