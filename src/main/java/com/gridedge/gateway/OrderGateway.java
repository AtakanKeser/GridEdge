package com.gridedge.gateway;

import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.ExecutionListener;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.risk.RiskEngine;
import com.gridedge.risk.RiskResult;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The trading system's single exit to the exchange.
 *
 * <p>Every new order runs through the {@link RiskEngine} and is only sent when it is approved.
 * Execution reports coming back from the exchange update the risk engine first and are then passed
 * on to the listener (the strategy).
 */
public final class OrderGateway implements ExecutionListener {

    private final int traderId;
    private final RiskEngine riskEngine;
    private final OrderSender sender;
    private final Map<Integer, IdGenerator> clientOrderIds = new HashMap<>();
    private ExecutionListener listener = report -> { };
    private long ordersSent;
    private long riskRejects;

    public OrderGateway(int traderId, RiskEngine riskEngine, OrderSender sender) {
        this.traderId = traderId;
        this.riskEngine = Objects.requireNonNull(riskEngine, "riskEngine");
        this.sender = Objects.requireNonNull(sender, "sender");
    }

    public int traderId() {
        return traderId;
    }

    /** Receives every execution report after the risk engine has seen it. */
    public void setListener(ExecutionListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    /** Builds a new order with the next client order id of the instrument. It is not sent yet. */
    public NewOrderRequest newOrder(int instrumentId, Side side, long priceTicks, long quantity) {
        long clientOrderId = clientOrderIds.computeIfAbsent(instrumentId, IdGenerator::forInstrument).next();
        return new NewOrderRequest(traderId, clientOrderId, instrumentId, side, priceTicks, quantity);
    }

    /** Runs the pre-trade risk checks and sends the order only if they pass. */
    public RiskResult send(NewOrderRequest order) {
        if (order.traderId() != traderId) {
            throw new IllegalArgumentException("order belongs to trader " + order.traderId());
        }
        RiskResult result = riskEngine.check(order);
        if (result.isApproved()) {
            riskEngine.onOrderSent(order);
            ordersSent++;
            sender.send(order);
        } else {
            riskRejects++;
        }
        return result;
    }

    /** Cancels one of our orders. Cancels are never blocked, they can only reduce risk. */
    public void cancel(int instrumentId, long clientOrderId) {
        sender.send(new CancelRequest(traderId, clientOrderId, instrumentId));
    }

    @Override
    public void onExecutionReport(ExecutionReport report) {
        riskEngine.onExecutionReport(report);
        listener.onExecutionReport(report);
    }

    public long ordersSent() {
        return ordersSent;
    }

    public long riskRejects() {
        return riskRejects;
    }
}
