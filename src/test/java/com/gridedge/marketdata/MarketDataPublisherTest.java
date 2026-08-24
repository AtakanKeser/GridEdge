package com.gridedge.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gridedge.book.MatchingEngine;
import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarketDataPublisherTest {

    private static final int DK1 = 1;

    private final List<MarketDataEvent> events = new ArrayList<>();
    private final MarketDataPublisher publisher = new MarketDataPublisher(DK1, events::add);
    private final MatchingEngine engine = new MatchingEngine(DK1, new TreeMapOrderBook(), new IdGenerator(1), publisher);

    @Test
    void restingOrdersBecomeAdds() {
        engine.submit(order(1, Side.BUY, 4_980, 10));

        assertEquals(List.of(MarketDataEvent.add(DK1, 1, 1, Side.BUY, 4_980, 10)), events);
    }

    @Test
    void partialFillOfARestingOrderIsATradeFollowedByAModify() {
        engine.submit(order(1, Side.SELL, 5_000, 10));

        engine.submit(order(2, Side.BUY, 5_000, 4));

        assertEquals(List.of(
                MarketDataEvent.add(DK1, 1, 1, Side.SELL, 5_000, 10),
                MarketDataEvent.trade(DK1, 2, 1, Side.BUY, 5_000, 4),
                MarketDataEvent.modify(DK1, 3, 1, Side.SELL, 5_000, 6)), events);
    }

    @Test
    void fullFillOfARestingOrderIsATradeFollowedByADelete() {
        engine.submit(order(1, Side.BUY, 4_990, 3));

        engine.submit(order(2, Side.SELL, 4_990, 3));

        assertEquals(List.of(
                MarketDataEvent.add(DK1, 1, 1, Side.BUY, 4_990, 3),
                MarketDataEvent.trade(DK1, 2, 1, Side.SELL, 4_990, 3),
                MarketDataEvent.delete(DK1, 3, 1, Side.BUY, 4_990)), events);
    }

    @Test
    void remainderOfTheAggressorIsAddedAfterTheTrades() {
        engine.submit(order(1, Side.SELL, 5_000, 4));

        engine.submit(order(2, Side.BUY, 5_010, 10));

        assertEquals(List.of(MarketDataType.ADD, MarketDataType.TRADE, MarketDataType.DELETE, MarketDataType.ADD),
                events.stream().map(MarketDataEvent::type).toList());
        assertEquals(MarketDataEvent.add(DK1, 4, 2, Side.BUY, 5_010, 6), events.get(3));
    }

    @Test
    void cancelsBecomeDeletes() {
        engine.submit(order(1, Side.SELL, 5_000, 4));

        engine.cancel(1);

        assertEquals(MarketDataEvent.delete(DK1, 2, 1, Side.SELL, 5_000), events.get(1));
    }

    @Test
    void sequenceGrowsByExactlyOnePerEvent() {
        engine.submit(order(1, Side.SELL, 5_000, 1));
        engine.submit(order(2, Side.SELL, 5_010, 1));
        engine.submit(order(3, Side.BUY, 5_010, 3));
        engine.cancel(3);

        for (int i = 0; i < events.size(); i++) {
            assertEquals(i + 1, events.get(i).sequence());
        }
        assertEquals(events.size(), publisher.lastSequence());
    }

    private static Order order(long orderId, Side side, long priceTicks, long quantity) {
        return new Order(orderId, 1, orderId, DK1, side, priceTicks, quantity);
    }
}
