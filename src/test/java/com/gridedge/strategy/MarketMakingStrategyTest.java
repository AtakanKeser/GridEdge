package com.gridedge.strategy;

import static com.gridedge.strategy.StrategyHarness.DK1;
import static com.gridedge.strategy.StrategyHarness.US;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Quoting behaviour without inventory skew. */
class MarketMakingStrategyTest {

    private final StrategyHarness harness = new StrategyHarness(new StrategyConfig(10, 5, 0, 50));
    private final MarketMakingStrategy strategy = harness.strategy;

    @Test
    void quotesAroundTheMidPrice() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);

        assertQuote(strategy.bidQuote(), "49.90");
        assertQuote(strategy.askQuote(), "50.10");
        assertEquals(Prices.toTicks("49.90"), harness.exchange.book(DK1).bestBid());
        assertEquals(Prices.toTicks("50.10"), harness.exchange.book(DK1).bestAsk());
    }

    @Test
    void doesNotQuoteWithoutATwoSidedMarket() {
        harness.otherOrder(Side.BUY, "49.80", 10);

        assertNull(strategy.bidQuote());
        assertNull(strategy.askQuote());
        assertTrue(harness.sent.isEmpty());
    }

    @Test
    void cancelsAndReplacesQuotesWhenTheMarketMoves() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);
        Quote oldBid = strategy.bidQuote();

        harness.otherOrder(Side.SELL, "50.00", 10); // new best ask: fair value drops to 49.90

        assertTrue(harness.sent.contains(new CancelRequest(US, oldBid.clientOrderId(), DK1)));
        assertQuote(strategy.bidQuote(), "49.80");
        assertQuote(strategy.askQuote(), "50.00");
    }

    @Test
    void keepsItsQuotesWhileTheFairValueIsUnchanged() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);
        int requestsSoFar = harness.sent.size();

        harness.otherOrder(Side.BUY, "49.50", 10); // deeper in the book, best prices unchanged

        assertEquals(requestsSoFar, harness.sent.size());
    }

    @Test
    void ownQuotesDoNotMoveTheFairValue() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);

        // Our quotes are now the best bid and ask. If they counted, the strategy would keep
        // chasing itself; instead exactly one BUY and one SELL were sent.
        assertEquals(Prices.toTicks("49.90"), harness.marketData.book(DK1).bestBid());
        assertEquals(2, harness.sent.stream().filter(NewOrderRequest.class::isInstance).count());
    }

    @Test
    void placesANewQuoteAfterTheOldOneWasFilled() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);
        long firstBid = strategy.bidQuote().clientOrderId();

        harness.otherOrder(Side.SELL, "49.90", 5); // fills our whole bid

        assertEquals(5, harness.position());
        assertNotNull(strategy.bidQuote());
        assertNotEquals(firstBid, strategy.bidQuote().clientOrderId());
        assertQuote(strategy.bidQuote(), "49.90");
    }

    @Test
    void partialFillKeepsTheQuote() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);

        harness.otherOrder(Side.SELL, "49.90", 2);

        assertEquals(3, strategy.bidQuote().remainingQuantity());
        assertEquals(2, harness.position());
    }

    @Test
    void pullsQuotesWhenTheMarketBecomesOneSided() {
        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);

        harness.otherOrder(Side.BUY, "50.20", 15); // buys our ask and every other ask

        assertEquals(-5, harness.position());
        assertNull(strategy.bidQuote());
        assertNull(strategy.askQuote());
        assertEquals(Prices.toTicks("49.80"), harness.exchange.book(DK1).bestBid()); // our bid was cancelled
    }

    @Test
    void killSwitchStopsNewQuotes() {
        harness.killSwitch.activate("test");

        harness.otherOrder(Side.BUY, "49.80", 10);
        harness.otherOrder(Side.SELL, "50.20", 10);

        assertNull(strategy.bidQuote());
        assertNull(strategy.askQuote());
        assertEquals(2, harness.orders.riskRejects());
    }

    @Test
    void queuedRequestsDoNotMakeTheStrategyChaseItself() {
        // Regression test: while cancels were still queued, the old quotes sat in the book and
        // were taken for other participants' orders, so every update moved the fair value again.
        StrategyHarness queued = new StrategyHarness(new StrategyConfig(10, 5, 0, 50), true);
        queued.otherOrder(Side.BUY, "49.80", 10);
        queued.otherOrder(Side.SELL, "50.20", 10);
        int requestsSoFar = queued.sent.size();

        queued.otherOrder(Side.SELL, "50.00", 10);

        // Cancels go out before the new quotes, and then the strategy is settled.
        List<OrderRequest> reaction = queued.sent.subList(requestsSoFar, queued.sent.size());
        assertEquals(List.of(CancelRequest.class, CancelRequest.class, NewOrderRequest.class, NewOrderRequest.class),
                reaction.stream().map(Object::getClass).toList());
        assertQuote(queued.strategy.bidQuote(), "49.80");
        assertQuote(queued.strategy.askQuote(), "50.00");
    }

    static void assertQuote(Quote quote, String price) {
        assertNotNull(quote);
        assertEquals(Prices.toTicks(price), quote.priceTicks());
    }
}
