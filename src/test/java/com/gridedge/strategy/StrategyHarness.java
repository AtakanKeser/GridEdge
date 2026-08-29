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
import java.util.ArrayList;
import java.util.List;

/**
 * A complete trading stack around one strategy, wired synchronously for tests: exchange, market-data
 * gateway, risk engine and order gateway.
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
    private long otherClientOrderId = 1;

    StrategyHarness(StrategyConfig config) {
        orders = new OrderGateway(US, risk, request -> {
            sent.add(request);
            exchange.submit(request);
        });
        strategy = new MarketMakingStrategy(DK1, config, orders, positions);
        exchange.addInstrument(Instrument.of(DK1, "DK1-2026-10-01-14:00"));
        exchange.addMarketDataListener(marketData);
        exchange.connect(US, orders);
        orders.setListener(strategy);
        marketData.subscribe(DK1);
        marketData.setListener(strategy);
    }

    /** Another participant sends an order, then the gateway publishes the updated book. */
    void otherOrder(Side side, String price, long quantity) {
        exchange.submit(new NewOrderRequest(OTHER, otherClientOrderId++, DK1, side, Prices.toTicks(price), quantity));
        marketData.flushUpdates();
    }

    long position() {
        return positions.position(DK1);
    }
}
