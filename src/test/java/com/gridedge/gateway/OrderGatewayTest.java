package com.gridedge.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.ExecType;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.exchange.SimulatedExchange;
import com.gridedge.risk.KillSwitch;
import com.gridedge.risk.MarketDataHealth;
import com.gridedge.risk.PositionTracker;
import com.gridedge.risk.RiskEngine;
import com.gridedge.risk.RiskLimits;
import com.gridedge.risk.RiskResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrderGatewayTest {

    private static final int TRADER = 1;
    private static final int DK1 = 1;

    private final List<OrderRequest> sent = new ArrayList<>();
    private final KillSwitch killSwitch = new KillSwitch();
    private final RiskEngine risk =
            new RiskEngine(RiskLimits.defaults(), new PositionTracker(), killSwitch, MarketDataHealth.ALWAYS_HEALTHY);
    private final OrderGateway gateway = new OrderGateway(TRADER, risk, sent::add);

    @Test
    void sendsApprovedOrders() {
        NewOrderRequest order = gateway.newOrder(DK1, Side.BUY, 4_980, 10);

        assertEquals(RiskResult.APPROVED, gateway.send(order));

        assertEquals(List.of(order), sent);
        assertEquals(1, risk.openOrderCount(DK1));
        assertEquals(1, gateway.ordersSent());
    }

    @Test
    void keepsRejectedOrdersInside() {
        assertEquals(RiskResult.ORDER_TOO_LARGE, gateway.send(gateway.newOrder(DK1, Side.BUY, 4_980, 51)));

        assertTrue(sent.isEmpty());
        assertEquals(1, gateway.riskRejects());
    }

    @Test
    void cancelsAreNeverBlocked() {
        killSwitch.activate("test");

        gateway.cancel(DK1, 5);

        assertEquals(List.of(new CancelRequest(TRADER, 5, DK1)), sent);
    }

    @Test
    void clientOrderIdsComeFromTheRangeOfTheInstrument() {
        assertEquals(1_000_000_001L, gateway.newOrder(1, Side.BUY, 4_980, 1).clientOrderId());
        assertEquals(1_000_000_002L, gateway.newOrder(1, Side.BUY, 4_980, 1).clientOrderId());
        assertEquals(2_000_000_001L, gateway.newOrder(2, Side.BUY, 4_980, 1).clientOrderId());
    }

    @Test
    void refusesOrdersOfAnotherTrader() {
        NewOrderRequest foreign = new NewOrderRequest(99, 1, DK1, Side.BUY, 4_980, 1);

        assertThrows(IllegalArgumentException.class, () -> gateway.send(foreign));
    }

    @Test
    void roundTripThroughTheExchangeUpdatesRiskAndTheListener() {
        SimulatedExchange exchange = new SimulatedExchange();
        exchange.addInstrument(Instrument.of(DK1, "DK1-2026-10-01-14:00"));
        OrderGateway connected = new OrderGateway(TRADER, risk, exchange::submit);
        exchange.connect(TRADER, connected);
        List<ExecutionReport> strategyReports = new ArrayList<>();
        connected.setListener(strategyReports::add);

        connected.send(connected.newOrder(DK1, Side.BUY, 4_980, 10));
        exchange.submit(new NewOrderRequest(99, 1, DK1, Side.SELL, 4_980, 10)); // someone hits our bid

        assertEquals(List.of(ExecType.ACK, ExecType.FILL), strategyReports.stream().map(ExecutionReport::type).toList());
        assertEquals(10, risk.positions().position(DK1));
        assertEquals(0, risk.openOrderCount(DK1));
    }
}
