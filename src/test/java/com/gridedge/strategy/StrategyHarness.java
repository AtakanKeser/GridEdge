package com.gridedge.strategy;

import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A complete trading stack around one strategy for tests: exchange, market-data gateway, risk engine
 * and order gateway. Our requests reach the exchange immediately, or - in queued mode - wait in a
 * queue like they do in the trading engine.
 */
final class StrategyHarness {

    static final int DK1 = 1;
    static final int US = 1;
    private static final int OTHER = 50;

    final SimulatedExchange exchange = new SimulatedExchange();
    final MarketDataGateway marketData = new MarketDataGateway(TreeMapOrderBook::new);
    final KillSwitch killSwitch = new KillSwitch();
    final PositionTracker positions = new PositionTracker();
    final RiskEngine risk =
            new RiskEngine(RiskLimits.defaults(), positions, killSwitch, MarketDataHealth.ALWAYS_HEALTHY);
    final List<OrderRequest> sent = new ArrayList<>();
    final OrderGateway orders;
    final MarketMakingStrategy strategy;
    private final ArrayDeque<OrderRequest> queue = new ArrayDeque<>();
    private long otherClientOrderId = 1;

    StrategyHarness(StrategyConfig config) {
        this(config, false);
    }

    StrategyHarness(StrategyConfig config, boolean queued) {
        orders = new OrderGateway(US, risk, request -> {
            sent.add(request);
            if (queued) {
                queue.add(request);
            } else {
                exchange.submit(request);
            }
        });
        strategy = new MarketMakingStrategy(DK1, config, orders, positions);
        exchange.addInstrument(Instrument.of(DK1, "DK1-2026-10-01-14:00"));
        exchange.addMarketDataListener(marketData);
        exchange.connect(US, orders);
        orders.setListener(strategy);
        marketData.subscribe(DK1);
        marketData.setListener(strategy);
    }

    /**
     * Another participant sends an order, then the gateway publishes the updated book. In queued
     * mode our own requests are processed afterwards, one by one, until nothing is left.
     */
    void otherOrder(Side side, String price, long quantity) {
        exchange.submit(new NewOrderRequest(OTHER, otherClientOrderId++, DK1, side, Prices.toTicks(price), quantity));
        marketData.flushUpdates();
        int processed = 0;
        OrderRequest request;
        while ((request = queue.poll()) != null) {
            if (++processed > 1_000) {
                throw new AssertionError("the strategy keeps sending requests: feedback loop");
            }
            exchange.submit(request);
            marketData.flushUpdates();
        }
    }

    long position() {
        return positions.position(DK1);
    }
}
