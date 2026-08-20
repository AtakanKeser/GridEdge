package com.gridedge.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gridedge.domain.ExecType;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Prices;
import com.gridedge.domain.RejectReason;
import com.gridedge.domain.Side;
import com.gridedge.exchange.NewOrderRequest;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RiskEngineTest {

    private static final int DK1 = 1;
    private static final int DK2 = 2;
    private static final int TRADER = 1;

    private final KillSwitch killSwitch = new KillSwitch();
    private final Set<Integer> unhealthyInstruments = new HashSet<>();
    private final RiskLimits limits = new RiskLimits(50, 100, 3, Prices.toTicks("-100.00"), Prices.toTicks("1000.00"));
    private final RiskEngine risk =
            new RiskEngine(limits, new PositionTracker(), killSwitch, id -> !unhealthyInstruments.contains(id));
    private long nextClientOrderId = 1;

    @Test
    void approvesOrdersWithinEveryLimit() {
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.BUY, "49.80", 10)));
    }

    @Test
    void killSwitchBlocksNewOrdersUntilItIsReset() {
        killSwitch.activate("test");

        assertEquals(RiskResult.KILL_SWITCH_ACTIVE, risk.check(order(DK1, Side.BUY, "49.80", 10)));

        killSwitch.reset();

        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.BUY, "49.80", 10)));
    }

    @Test
    void unhealthyMarketDataBlocksOnlyThatInstrument() {
        unhealthyInstruments.add(DK1);

        assertEquals(RiskResult.MARKET_DATA_UNHEALTHY, risk.check(order(DK1, Side.BUY, "49.80", 10)));
        assertEquals(RiskResult.APPROVED, risk.check(order(DK2, Side.BUY, "49.80", 10)));
    }

    @Test
    void rejectsOrdersAboveTheMaximumSize() {
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.SELL, "50.00", 50)));
        assertEquals(RiskResult.ORDER_TOO_LARGE, risk.check(order(DK1, Side.SELL, "50.00", 51)));
    }

    @Test
    void rejectsPricesOutsideTheConfiguredRange() {
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.SELL, "-100.00", 1)));
        assertEquals(RiskResult.PRICE_OUT_OF_BOUNDS, risk.check(order(DK1, Side.SELL, "-100.01", 1)));
        assertEquals(RiskResult.PRICE_OUT_OF_BOUNDS, risk.check(order(DK1, Side.BUY, "1000.01", 1)));
    }

    @Test
    void limitsTheNumberOfOpenOrdersPerInstrument() {
        NewOrderRequest first = sendApproved(order(DK1, Side.BUY, "49.00", 1));
        sendApproved(order(DK1, Side.BUY, "48.00", 1));
        sendApproved(order(DK1, Side.BUY, "47.00", 1));

        assertEquals(RiskResult.TOO_MANY_OPEN_ORDERS, risk.check(order(DK1, Side.BUY, "46.00", 1)));
        assertEquals(RiskResult.APPROVED, risk.check(order(DK2, Side.BUY, "46.00", 1)));

        risk.onExecutionReport(report(ExecType.CANCELED, first, 0, 0));

        assertEquals(2, risk.openOrderCount(DK1));
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.BUY, "46.00", 1)));
    }

    @Test
    void finalReportsCloseOpenOrders() {
        NewOrderRequest filled = sendApproved(order(DK1, Side.BUY, "49.00", 5));
        NewOrderRequest rejected = sendApproved(order(DK1, Side.BUY, "48.00", 5));
        NewOrderRequest partial = sendApproved(order(DK1, Side.BUY, "47.00", 5));

        risk.onExecutionReport(report(ExecType.FILL, filled, 5, 0));
        risk.onExecutionReport(report(ExecType.REJECT, rejected, 0, 0));
        risk.onExecutionReport(report(ExecType.PARTIAL_FILL, partial, 2, 3));

        assertEquals(1, risk.openOrderCount(DK1)); // only the partially filled order is still open
    }

    @Test
    void fillsMoveThePosition() {
        NewOrderRequest buy = sendApproved(order(DK1, Side.BUY, "49.00", 30));
        NewOrderRequest sell = sendApproved(order(DK1, Side.SELL, "50.00", 10));

        risk.onExecutionReport(report(ExecType.FILL, buy, 30, 0));
        risk.onExecutionReport(report(ExecType.PARTIAL_FILL, sell, 4, 6));

        assertEquals(26, risk.positions().position(DK1));
        assertEquals(0, risk.positions().position(DK2));
    }

    @Test
    void blocksOrdersThatWouldBreakThePositionLimit() {
        NewOrderRequest first = sendApproved(order(DK1, Side.BUY, "49.00", 50));
        NewOrderRequest second = sendApproved(order(DK1, Side.BUY, "49.00", 50));
        risk.onExecutionReport(report(ExecType.FILL, first, 50, 0));
        risk.onExecutionReport(report(ExecType.FILL, second, 50, 0));

        // Long 100 MWh = the limit: buying more is blocked, selling (reducing) is fine.
        assertEquals(RiskResult.POSITION_LIMIT, risk.check(order(DK1, Side.BUY, "49.00", 1)));
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.SELL, "49.00", 50)));
    }

    @Test
    void projectedPositionIncludesOpenOrdersOnTheSameSide() {
        sendApproved(order(DK1, Side.BUY, "49.00", 50));
        sendApproved(order(DK1, Side.BUY, "48.00", 40));

        // Nothing has traded, but if both open bids fill we are long 90 MWh: 11 more is too much.
        assertEquals(RiskResult.POSITION_LIMIT, risk.check(order(DK1, Side.BUY, "47.00", 11)));
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.BUY, "47.00", 10)));
        assertEquals(RiskResult.APPROVED, risk.check(order(DK1, Side.SELL, "51.00", 50)));
    }

    @Test
    void fillsAndCancelsReleaseOpenQuantity() {
        NewOrderRequest bid = sendApproved(order(DK1, Side.BUY, "49.00", 50));
        NewOrderRequest secondBid = sendApproved(order(DK1, Side.BUY, "48.00", 30));

        risk.onExecutionReport(report(ExecType.PARTIAL_FILL, bid, 20, 30));
        assertEquals(60, risk.openQuantity(DK1, Side.BUY));
        assertEquals(20, risk.positions().position(DK1));

        risk.onExecutionReport(report(ExecType.CANCELED, secondBid, 0, 0));
        assertEquals(30, risk.openQuantity(DK1, Side.BUY));
        assertEquals(0, risk.openQuantity(DK1, Side.SELL));
    }

    private NewOrderRequest order(int instrumentId, Side side, String price, long quantity) {
        return new NewOrderRequest(TRADER, nextClientOrderId++, instrumentId, side, Prices.toTicks(price), quantity);
    }

    /** Checks and registers an order the same way the order gateway does. */
    private NewOrderRequest sendApproved(NewOrderRequest order) {
        assertEquals(RiskResult.APPROVED, risk.check(order));
        risk.onOrderSent(order);
        return order;
    }

    private static ExecutionReport report(ExecType type, NewOrderRequest order, long lastQuantity, long leaves) {
        return new ExecutionReport(type, order.traderId(), order.clientOrderId(), 1, order.instrumentId(),
                order.side(), order.priceTicks(), lastQuantity, order.priceTicks(), leaves, 0,
                type == ExecType.REJECT ? RejectReason.INVALID_QUANTITY : RejectReason.NONE);
    }
}
