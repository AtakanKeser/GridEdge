package com.gridedge.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Side;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.marketdata.FeedState;
import com.gridedge.risk.RiskLimits;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.SimulatedInstrument;
import com.gridedge.strategy.StrategyConfig;
import com.gridedge.testutil.Books;
import java.util.List;
import org.junit.jupiter.api.Test;

class TradingEngineTest {

    private static final Instrument DK1 = Instrument.of(1, "DK1-2026-10-01-14:00");

    private final TradingEngine engine = new TradingEngine(new EngineConfig(List.of(DK1), TreeMapOrderBook::new,
            RiskLimits.defaults(), new StrategyConfig(10, 5, 1, 50)));
    private long clientOrderId = 1;

    @Test
    void strategyQuotesOnceTheMarketIsTwoSided() {
        marketOrder(Side.BUY, 4_980, 10);
        marketOrder(Side.SELL, 5_020, 10);

        assertEquals(4_990, engine.exchangeBook(1).bestBid());
        assertEquals(5_010, engine.exchangeBook(1).bestAsk());
        assertEquals(2, engine.stats().strategyOrders());
    }

    @Test
    void requotingSettlesAfterOneCancelAndReplacePerSide() {
        marketOrder(Side.BUY, 4_980, 10);
        marketOrder(Side.SELL, 5_020, 10);
        long requestsBefore = engine.stats().requests();

        marketOrder(Side.SELL, 5_000, 10); // the fair value drops to 49.90

        // The market event itself, then cancel bid, cancel ask, new bid, new ask - and nothing more.
        assertEquals(5, engine.stats().requests() - requestsBefore);
        assertEquals(4_980, engine.strategy(1).bidQuote().priceTicks());
        assertEquals(5_000, engine.strategy(1).askQuote().priceTicks());
    }

    @Test
    void fillsMoveOurPositionAndAreCounted() {
        marketOrder(Side.BUY, 4_980, 10);
        marketOrder(Side.SELL, 5_020, 10);

        marketOrder(Side.SELL, 4_990, 5); // hits our bid

        assertEquals(5, engine.positions().position(1));
        assertEquals(1, engine.stats().trades());
        assertEquals(5, engine.stats().tradedVolume());
    }

    @Test
    void runsAGeneratedMarketAndKeepsTheLocalBookInSync() {
        MarketEventGenerator generator = new MarketEventGenerator(7, List.of(new SimulatedInstrument(DK1, 5_000)), 4);

        for (int i = 0; i < 20_000; i++) {
            engine.onMarketEvent(generator.next());
        }

        EngineStats stats = engine.stats();
        assertTrue(stats.trades() > 1_000, "trades: " + stats.trades());
        assertTrue(stats.strategyOrders() > 100, "strategy orders: " + stats.strategyOrders());
        assertTrue(engine.positions().tradedVolume(1) > 0);
        assertEquals(Books.contents(engine.exchangeBook(1)), Books.contents(engine.localBook(1)));
    }

    @Test
    void aLostMarketDataMessageStopsTradingOnThatInstrument() {
        // The feed filter loses the 3rd market-data message of the instrument: our own bid.
        TradingEngine lossy = new TradingEngine(new EngineConfig(List.of(DK1), TreeMapOrderBook::new,
                RiskLimits.defaults(), new StrategyConfig(10, 5, 1, 50),
                gateway -> event -> {
                    if (event.sequence() != 3) {
                        gateway.onMarketData(event);
                    }
                }));
        lossy.onMarketEvent(new NewOrderRequest(1_001, 1, 1, Side.BUY, 4_980, 10));
        lossy.onMarketEvent(new NewOrderRequest(1_001, 2, 1, Side.SELL, 5_020, 10));

        assertEquals(FeedState.STALE, lossy.feedState(1));
        assertEquals(1, lossy.stats().feedGaps());
        // The strategy pulled its quotes as soon as the gap was seen.
        assertEquals(4_980, lossy.exchangeBook(1).bestBid());
        assertEquals(5_020, lossy.exchangeBook(1).bestAsk());

        lossy.onMarketEvent(new NewOrderRequest(1_001, 3, 1, Side.SELL, 5_000, 10));

        assertEquals(2, lossy.stats().strategyOrders()); // no new quotes while blind
    }

    private void marketOrder(Side side, long priceTicks, long quantity) {
        engine.onMarketEvent(new NewOrderRequest(1_001, clientOrderId++, 1, side, priceTicks, quantity));
    }
}
