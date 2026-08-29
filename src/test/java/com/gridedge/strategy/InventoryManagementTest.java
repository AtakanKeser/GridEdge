package com.gridedge.strategy;

import static com.gridedge.strategy.MarketMakingStrategyTest.assertQuote;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.gridedge.domain.Side;
import org.junit.jupiter.api.Test;

/**
 * Inventory skew: the market is 49.50 / 50.50 (fair value 50.00), quotes sit €0.10 around the fair
 * value and every MWh of inventory moves the fair value by 2 ticks.
 */
class InventoryManagementTest {

    private final StrategyHarness harness = harnessWithSkew(2);

    @Test
    void flatStrategyQuotesSymmetrically() {
        assertQuote(harness.strategy.bidQuote(), "49.90");
        assertQuote(harness.strategy.askQuote(), "50.10");
    }

    @Test
    void longPositionMakesTheBidLessAndTheAskMoreAggressive() {
        harness.otherOrder(Side.SELL, "49.90", 5); // hits our bid: long 5 MWh

        // Fair value 50.00 - 5 MWh * 2 ticks = 49.90.
        assertEquals(5, harness.position());
        assertQuote(harness.strategy.bidQuote(), "49.80");
        assertQuote(harness.strategy.askQuote(), "50.00");
    }

    @Test
    void shortPositionMakesTheAskLessAndTheBidMoreAggressive() {
        harness.otherOrder(Side.BUY, "50.10", 5); // lifts our ask: short 5 MWh

        // Fair value 50.00 + 5 MWh * 2 ticks = 50.10.
        assertEquals(-5, harness.position());
        assertQuote(harness.strategy.bidQuote(), "50.00");
        assertQuote(harness.strategy.askQuote(), "50.20");
    }

    @Test
    void skewNeverMakesAQuoteCrossTheMarket() {
        StrategyHarness aggressive = harnessWithSkew(50);

        aggressive.otherOrder(Side.SELL, "49.90", 5); // long 5 MWh: fair value 50.00 - 2.50 = 47.50

        // The ask would be 47.60, below the best bid of 49.50: it stays one tick above it instead.
        assertQuote(aggressive.strategy.askQuote(), "49.51");
        assertQuote(aggressive.strategy.bidQuote(), "47.40");
    }

    @Test
    void stopsBuyingAtTheInventoryLimit() {
        harness.otherOrder(Side.SELL, "49.90", 5); // long 5, new bid at 49.80
        harness.otherOrder(Side.SELL, "49.80", 5); // long 10 = the limit

        assertEquals(10, harness.position());
        assertNull(harness.strategy.bidQuote());
        // Fair value 50.00 - 10 MWh * 2 ticks = 49.80: the ask keeps working the position down.
        assertQuote(harness.strategy.askQuote(), "49.90");
    }

    private static StrategyHarness harnessWithSkew(long skewTicksPerMwh) {
        StrategyHarness harness = new StrategyHarness(new StrategyConfig(10, 5, skewTicksPerMwh, 10));
        harness.otherOrder(Side.BUY, "49.50", 20);
        harness.otherOrder(Side.SELL, "50.50", 20);
        return harness;
    }
}
