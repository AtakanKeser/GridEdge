package com.gridedge.risk;

import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Side;
import com.gridedge.exchange.NewOrderRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Pre-trade risk checks.
 *
 * <p>Every new order goes through {@link #check} before it is sent to the exchange. Approved orders
 * are registered with {@link #onOrderSent}, and the engine then follows their execution reports so
 * it always knows how many orders are open and what the position is.
 *
 * <p>Cancels are never checked: removing an order can only reduce risk.
 */
public final class RiskEngine {

    private final RiskLimits limits;
    private final PositionTracker positions;
    private final KillSwitch killSwitch;
    private final MarketDataHealth marketDataHealth;
    /** Instrument of each open order, by client order id. */
    private final Map<Long, Integer> openOrders = new HashMap<>();
    private final Map<Integer, Exposure> exposures = new HashMap<>();

    public RiskEngine(RiskLimits limits, PositionTracker positions, KillSwitch killSwitch,
                      MarketDataHealth marketDataHealth) {
        this.limits = Objects.requireNonNull(limits, "limits");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.killSwitch = Objects.requireNonNull(killSwitch, "killSwitch");
        this.marketDataHealth = Objects.requireNonNull(marketDataHealth, "marketDataHealth");
    }

    public RiskLimits limits() {
        return limits;
    }

    /** Positions built from our fills; the risk engine keeps them up to date. */
    public PositionTracker positions() {
        return positions;
    }

    /** Checks a new order against every limit and returns the first one it breaks, or APPROVED. */
    public RiskResult check(NewOrderRequest order) {
        if (killSwitch.isActive()) {
            return RiskResult.KILL_SWITCH_ACTIVE;
        }
        if (!marketDataHealth.isHealthy(order.instrumentId())) {
            return RiskResult.MARKET_DATA_UNHEALTHY;
        }
        if (order.quantity() > limits.maxOrderQuantity()) {
            return RiskResult.ORDER_TOO_LARGE;
        }
        if (order.priceTicks() < limits.minPriceTicks() || order.priceTicks() > limits.maxPriceTicks()) {
            return RiskResult.PRICE_OUT_OF_BOUNDS;
        }
        Exposure exposure = exposure(order.instrumentId());
        if (exposure.openOrders >= limits.maxOpenOrders()) {
            return RiskResult.TOO_MANY_OPEN_ORDERS;
        }
        if (breaksPositionLimit(positions.position(order.instrumentId()), order)) {
            return RiskResult.POSITION_LIMIT;
        }
        return RiskResult.APPROVED;
    }

    /** Registers an approved order that is being sent, so it counts as open straight away. */
    public void onOrderSent(NewOrderRequest order) {
        if (openOrders.putIfAbsent(order.clientOrderId(), order.instrumentId()) != null) {
            throw new IllegalStateException("client order id is already open: " + order.clientOrderId());
        }
        exposure(order.instrumentId()).openOrders++;
    }

    /** Follows the life of our orders: fills move the position, final reports close the order. */
    public void onExecutionReport(ExecutionReport report) {
        positions.onExecutionReport(report);
        if (report.isTerminal() && openOrders.remove(report.clientOrderId()) != null) {
            exposure(report.instrumentId()).openOrders--;
        }
    }

    public int openOrderCount(int instrumentId) {
        return exposure(instrumentId).openOrders;
    }

    /** Only orders that push the position further beyond the limit are blocked. */
    private boolean breaksPositionLimit(long position, NewOrderRequest order) {
        return order.side() == Side.BUY
                ? position + order.quantity() > limits.maxPosition()
                : position - order.quantity() < -limits.maxPosition();
    }

    private Exposure exposure(int instrumentId) {
        return exposures.computeIfAbsent(instrumentId, id -> new Exposure());
    }

    /** Open orders of one instrument. */
    private static final class Exposure {
        int openOrders;
    }
}
