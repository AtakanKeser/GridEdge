package com.gridedge.marketdata;

import com.gridedge.domain.Side;
import java.util.Objects;

/**
 * One message of the market-by-order feed.
 *
 * <p>Every instrument has its own sequence that starts at 1 and grows by exactly one per message,
 * so a receiver notices immediately when a message was lost.
 *
 * @param type         what happened
 * @param instrumentId instrument of the order book
 * @param sequence     position of this message in the instrument's feed
 * @param orderId      the resting order (for TRADE: the resting order that traded)
 * @param side         side of the order (for TRADE: the aggressor side)
 * @param priceTicks   price of the order or of the trade
 * @param quantity     ADD: order quantity, MODIFY: new remaining quantity, DELETE: 0,
 *                     TRADE: traded quantity
 */
public record MarketDataEvent(
        MarketDataType type,
        int instrumentId,
        long sequence,
        long orderId,
        Side side,
        long priceTicks,
        long quantity) {

    public MarketDataEvent {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(side, "side");
    }

    public static MarketDataEvent add(int instrumentId, long sequence, long orderId, Side side,
                                      long priceTicks, long quantity) {
        return new MarketDataEvent(MarketDataType.ADD, instrumentId, sequence, orderId, side, priceTicks, quantity);
    }

    public static MarketDataEvent modify(int instrumentId, long sequence, long orderId, Side side,
                                         long priceTicks, long remainingQuantity) {
        return new MarketDataEvent(MarketDataType.MODIFY, instrumentId, sequence, orderId, side, priceTicks,
                remainingQuantity);
    }

    public static MarketDataEvent delete(int instrumentId, long sequence, long orderId, Side side, long priceTicks) {
        return new MarketDataEvent(MarketDataType.DELETE, instrumentId, sequence, orderId, side, priceTicks, 0);
    }

    public static MarketDataEvent trade(int instrumentId, long sequence, long restingOrderId, Side aggressorSide,
                                        long priceTicks, long quantity) {
        return new MarketDataEvent(MarketDataType.TRADE, instrumentId, sequence, restingOrderId, aggressorSide,
                priceTicks, quantity);
    }
}
