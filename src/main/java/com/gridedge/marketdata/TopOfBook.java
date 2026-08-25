package com.gridedge.marketdata;

import com.gridedge.domain.Prices;

/**
 * Best bid and best ask of one instrument after the gateway applied feed message {@code sequence}.
 * Prices are {@link Prices#NO_PRICE} when a side of the book is empty.
 */
public record TopOfBook(
        int instrumentId,
        long sequence,
        long bidPriceTicks,
        long bidQuantity,
        long askPriceTicks,
        long askQuantity,
        long lastTradePriceTicks) {

    public boolean hasBid() {
        return bidPriceTicks != Prices.NO_PRICE;
    }

    public boolean hasAsk() {
        return askPriceTicks != Prices.NO_PRICE;
    }

    /** Mid price rounded down, or {@link Prices#NO_PRICE} unless both sides are present. */
    public long midPriceTicks() {
        return hasBid() && hasAsk() ? Math.floorDiv(bidPriceTicks + askPriceTicks, 2) : Prices.NO_PRICE;
    }

    @Override
    public String toString() {
        return "TopOfBook{instrument=" + instrumentId + ", seq=" + sequence
                + ", bid=" + bidQuantity + "@" + Prices.format(bidPriceTicks)
                + ", ask=" + askQuantity + "@" + Prices.format(askPriceTicks)
                + ", last=" + Prices.format(lastTradePriceTicks) + "}";
    }
}
