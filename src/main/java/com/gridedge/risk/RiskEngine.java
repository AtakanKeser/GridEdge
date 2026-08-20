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
 * <p>The position check is done on the <em>projected</em> position: the current position plus every
 * open order on the same side, as if they all filled. Otherwise several orders that each pass the
 * check on their own could together push the position far beyond the limit.
 *
 * <p>Cancels are never checked: removing an order can only reduce risk.
 */
public final class RiskEngine {

    private final RiskLimits limits;
    private final PositionTracker positions;
    private final KillSwitch killSwitch;
    private final MarketDataHealth marketDataHealth;
    /** Our open orders by client order id. */
    private final Map<Long, OpenOrder> openOrders = new HashMap<>();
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
        if (breaksPositionLimit(exposure, order)) {
            return RiskResult.POSITION_LIMIT;
        }
        return RiskResult.APPROVED;
    }

    /** Registers an approved order that is being sent, so it counts as open straight away. */
    public void onOrderSent(NewOrderRequest order) {
        OpenOrder open = new OpenOrder(order.instrumentId(), order.side(), order.quantity());
        if (openOrders.putIfAbsent(order.clientOrderId(), open) != null) {
            throw new IllegalStateException("client order id is already open: " + order.clientOrderId());
        }
        Exposure exposure = exposure(order.instrumentId());
        exposure.openOrders++;
        exposure.addOpenQuantity(order.side(), order.quantity());
    }

    /** Follows the life of our orders: fills move the position, final reports close the order. */
    public void onExecutionReport(ExecutionReport report) {
        positions.onExecutionReport(report);
        OpenOrder open = openOrders.get(report.clientOrderId());
        if (open == null) {
            return; // not one of our open orders (e.g. a reject of a late cancel)
        }
        Exposure exposure = exposure(open.instrumentId);
        if (report.isFill()) {
            open.remainingQuantity -= report.lastQuantity();
            exposure.addOpenQuantity(open.side, -report.lastQuantity());
        }
        if (report.isTerminal()) {
            // Whatever did not trade (cancelled or rejected quantity) is no longer at risk.
            openOrders.remove(report.clientOrderId());
            exposure.openOrders--;
            exposure.addOpenQuantity(open.side, -open.remainingQuantity);
        }
    }

    public int openOrderCount(int instrumentId) {
        return exposure(instrumentId).openOrders;
    }

    /** Open quantity on one side, i.e. how much the position could still move that way. */
    public long openQuantity(int instrumentId, Side side) {
        Exposure exposure = exposure(instrumentId);
        return side == Side.BUY ? exposure.openBuyQuantity : exposure.openSellQuantity;
    }

    /**
     * Worst case: this order and every open order on the same side fill. Only orders that push the
     * projected position beyond the limit are blocked, so reducing a position is always possible.
     */
    private boolean breaksPositionLimit(Exposure exposure, NewOrderRequest order) {
        long position = positions.position(order.instrumentId());
        return order.side() == Side.BUY
                ? position + exposure.openBuyQuantity + order.quantity() > limits.maxPosition()
                : position - exposure.openSellQuantity - order.quantity() < -limits.maxPosition();
    }

    private Exposure exposure(int instrumentId) {
        return exposures.computeIfAbsent(instrumentId, id -> new Exposure());
    }

    /** What the risk engine remembers about one of our open orders. */
    private static final class OpenOrder {
        final int instrumentId;
        final Side side;
        long remainingQuantity;

        OpenOrder(int instrumentId, Side side, long remainingQuantity) {
            this.instrumentId = instrumentId;
            this.side = side;
            this.remainingQuantity = remainingQuantity;
        }
    }

    /** Open orders of one instrument. */
    private static final class Exposure {
        int openOrders;
        long openBuyQuantity;
        long openSellQuantity;

        void addOpenQuantity(Side side, long quantity) {
            if (side == Side.BUY) {
                openBuyQuantity += quantity;
            } else {
                openSellQuantity += quantity;
            }
        }
    }
}
