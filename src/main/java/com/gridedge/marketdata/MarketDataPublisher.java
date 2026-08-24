package com.gridedge.marketdata;

import com.gridedge.book.MatchListener;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import com.gridedge.domain.Trade;
import java.util.Objects;

/**
 * Turns the order book changes of one instrument into sequenced market-by-order events.
 *
 * <p>It listens to the matching engine:
 * <ul>
 *   <li>an order that rests in the book becomes ADD;</li>
 *   <li>a cancelled order becomes DELETE;</li>
 *   <li>a trade becomes TRADE followed by MODIFY (resting order partially filled) or DELETE
 *       (resting order completely filled).</li>
 * </ul>
 * Replaying these events in order rebuilds exactly the same book, which is what the market-data
 * gateway on the trading side does.
 */
public final class MarketDataPublisher implements MatchListener {

    private final int instrumentId;
    private final MarketDataListener listener;
    private long lastSequence; // sequence of the last published event, 0 before the first one

    public MarketDataPublisher(int instrumentId, MarketDataListener listener) {
        this.instrumentId = instrumentId;
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    /** Sequence of the last published event (0 if nothing was published yet). */
    public long lastSequence() {
        return lastSequence;
    }

    @Override
    public void onOrderAdded(Order order) {
        publish(MarketDataType.ADD, order.orderId(), order.side(), order.priceTicks(), order.remainingQuantity());
    }

    @Override
    public void onOrderCanceled(Order order) {
        publish(MarketDataType.DELETE, order.orderId(), order.side(), order.priceTicks(), 0);
    }

    @Override
    public void onTrade(Trade trade, Order aggressor, Order resting) {
        publish(MarketDataType.TRADE, resting.orderId(), trade.aggressorSide(), trade.priceTicks(), trade.quantity());
        if (resting.isFilled()) {
            publish(MarketDataType.DELETE, resting.orderId(), resting.side(), resting.priceTicks(), 0);
        } else {
            publish(MarketDataType.MODIFY, resting.orderId(), resting.side(), resting.priceTicks(),
                    resting.remainingQuantity());
        }
    }

    private void publish(MarketDataType type, long orderId, Side side, long priceTicks, long quantity) {
        lastSequence++;
        listener.onMarketData(new MarketDataEvent(type, instrumentId, lastSequence, orderId, side, priceTicks, quantity));
    }
}
