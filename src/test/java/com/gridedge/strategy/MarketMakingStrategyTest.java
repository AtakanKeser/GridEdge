package com.gridedge.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.exchange.SimulatedExchange;
import com.gridedge.gateway.OrderGateway;
import com.gridedge.marketdata.MarketDataGateway;
import com.gridedge.risk.KillSwitch;
import com.gridedge.risk.MarketDataHealth;
import com.gridedge.risk.PositionTracker;
import com.gridedge.risk.RiskEngine;
import com.gridedge.risk.RiskLimits;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the strategy against a real exchange and market-data gateway, wired synchronously. */
class MarketMakingStrategyTest {

    private static final int DK1 = 1;
    private static final int US = 1;
    private static final int OTHER = 50;

    private final SimulatedExchange exchange = new SimulatedExchange();
    private final MarketDataGateway marketData = new MarketDataGateway(TreeMapOrderBook::new);
    private final KillSwitch killSwitch = new KillSwitch();
    private final PositionTracker positions = new PositionTracker();
    private final RiskEngine risk =
            new RiskEngine(RiskLimits.defaults(), positions, killSwitch, MarketDataHealth.ALWAYS_HEALTHY);
    private final List<OrderRequest> sent = new ArrayList<>();
    private final OrderGateway orders = new OrderGateway(US, risk, request -> {
        sent.add(request);
        exchange.submit(request);
    });
    private final MarketMakingStrategy strategy = new MarketMakingStrategy(DK1, new StrategyConfig(10, 5), orders);
    private long otherClientOrderId = 1;

    @BeforeEach
    void wireTheTradingStack() {
        exchange.addInstrument(Instrument.of(DK1, "DK1-2026-10-01-14:00"));
        exchange.addMarketDataListener(marketData);
        exchange.connect(US, orders);
        orders.setListener(strategy);
        marketData.subscribe(DK1);
        marketData.setListener(strategy);
    }

    @Test
    void quotesAroundTheMidPrice() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);

        assertQuote(strategy.bidQuote(), "49.90");
        assertQuote(strategy.askQuote(), "50.10");
        assertEquals(Prices.toTicks("49.90"), exchange.book(DK1).bestBid());
        assertEquals(Prices.toTicks("50.10"), exchange.book(DK1).bestAsk());
    }

    @Test
    void doesNotQuoteWithoutATwoSidedMarket() {
        otherOrder(Side.BUY, "49.80", 10);

        assertNull(strategy.bidQuote());
        assertNull(strategy.askQuote());
        assertTrue(sent.isEmpty());
    }

    @Test
    void cancelsAndReplacesQuotesWhenTheMarketMoves() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);
        Quote oldBid = strategy.bidQuote();

        otherOrder(Side.SELL, "50.00", 10); // new best ask: fair value drops to 49.90

        assertTrue(sent.contains(new CancelRequest(US, oldBid.clientOrderId(), DK1)));
        assertQuote(strategy.bidQuote(), "49.80");
        assertQuote(strategy.askQuote(), "50.00");
    }

    @Test
    void keepsItsQuotesWhileTheFairValueIsUnchanged() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);
        int requestsSoFar = sent.size();

        otherOrder(Side.BUY, "49.50", 10); // deeper in the book, best prices unchanged

        assertEquals(requestsSoFar, sent.size());
    }

    @Test
    void ownQuotesDoNotMoveTheFairValue() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);

        // Our 49.90 bid is the best bid now, but the fair value still comes from 49.80 / 50.20.
        assertEquals(Prices.toTicks("49.90"), marketData.book(DK1).bestBid());
        assertEquals(Prices.toTicks("50.00"), strategy.fairValue(marketData.book(DK1)));
    }

    @Test
    void placesANewQuoteAfterTheOldOneWasFilled() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);
        long firstBid = strategy.bidQuote().clientOrderId();

        otherOrder(Side.SELL, "49.90", 5); // fills our whole bid

        assertEquals(5, positions.position(DK1));
        assertNotNull(strategy.bidQuote());
        assertNotEquals(firstBid, strategy.bidQuote().clientOrderId());
        assertQuote(strategy.bidQuote(), "49.90");
    }

    @Test
    void partialFillKeepsTheQuote() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);

        otherOrder(Side.SELL, "49.90", 2);

        assertEquals(3, strategy.bidQuote().remainingQuantity());
        assertEquals(2, positions.position(DK1));
    }

    @Test
    void pullsQuotesWhenTheMarketBecomesOneSided() {
        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);

        otherOrder(Side.BUY, "50.20", 15); // buys our ask and every other ask

        assertEquals(-5, positions.position(DK1));
        assertNull(strategy.bidQuote());
        assertNull(strategy.askQuote());
        assertEquals(Prices.toTicks("49.80"), exchange.book(DK1).bestBid()); // our bid was cancelled
    }

    @Test
    void killSwitchStopsNewQuotes() {
        killSwitch.activate("test");

        otherOrder(Side.BUY, "49.80", 10);
        otherOrder(Side.SELL, "50.20", 10);

        assertNull(strategy.bidQuote());
        assertNull(strategy.askQuote());
        assertEquals(2, orders.riskRejects());
    }

    /** Another participant sends an order, then the gateway publishes the updated book. */
    private void otherOrder(Side side, String price, long quantity) {
        exchange.submit(new NewOrderRequest(OTHER, otherClientOrderId++, DK1, side, Prices.toTicks(price), quantity));
        marketData.flushUpdates();
    }

    private static void assertQuote(Quote quote, String price) {
        assertNotNull(quote);
        assertEquals(Prices.toTicks(price), quote.priceTicks());
    }
}
