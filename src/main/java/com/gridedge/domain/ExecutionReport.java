package com.gridedge.domain;

/**
 * Message from the exchange to the owner of an order describing what happened to it.
 *
 * @param type           what happened
 * @param traderId       owner of the order
 * @param clientOrderId  the owner's own id for the order
 * @param orderId        exchange order id (0 for rejected requests)
 * @param instrumentId   instrument of the order
 * @param side           side of the order ({@code null} if a rejected request had no side)
 * @param priceTicks     limit price of the order
 * @param lastQuantity   quantity of this fill (fills only)
 * @param lastPriceTicks price of this fill (fills only)
 * @param leavesQuantity quantity still open after this report
 * @param tradeId        id of the trade (fills only)
 * @param rejectReason   why the request was refused ({@link RejectReason#NONE} unless REJECT)
 */
public record ExecutionReport(
        ExecType type,
        int traderId,
        long clientOrderId,
        long orderId,
        int instrumentId,
        Side side,
        long priceTicks,
        long lastQuantity,
        long lastPriceTicks,
        long leavesQuantity,
        long tradeId,
        RejectReason rejectReason) {

    /** The order was accepted; nothing has traded yet. */
    public static ExecutionReport ack(Order order) {
        return new ExecutionReport(ExecType.ACK, order.traderId(), order.clientOrderId(), order.orderId(),
                order.instrumentId(), order.side(), order.priceTicks(), 0, 0,
                order.remainingQuantity(), 0, RejectReason.NONE);
    }

    /**
     * The order traded. Must be called after the fill was applied to the order: the report is a
     * FILL if nothing is left and a PARTIAL_FILL otherwise.
     */
    public static ExecutionReport fill(Order order, Trade trade) {
        ExecType type = order.isFilled() ? ExecType.FILL : ExecType.PARTIAL_FILL;
        return new ExecutionReport(type, order.traderId(), order.clientOrderId(), order.orderId(),
                order.instrumentId(), order.side(), order.priceTicks(), trade.quantity(), trade.priceTicks(),
                order.remainingQuantity(), trade.tradeId(), RejectReason.NONE);
    }

    /** The order left the book on request, so nothing is open anymore. */
    public static ExecutionReport canceled(Order order) {
        return new ExecutionReport(ExecType.CANCELED, order.traderId(), order.clientOrderId(), order.orderId(),
                order.instrumentId(), order.side(), order.priceTicks(), 0, 0, 0, 0, RejectReason.NONE);
    }

    /** The request was refused before it reached the order book. */
    public static ExecutionReport reject(int traderId, long clientOrderId, int instrumentId,
                                         Side side, long priceTicks, RejectReason reason) {
        return new ExecutionReport(ExecType.REJECT, traderId, clientOrderId, 0, instrumentId, side,
                priceTicks, 0, 0, 0, 0, reason);
    }

    public boolean isFill() {
        return type == ExecType.FILL || type == ExecType.PARTIAL_FILL;
    }

    /** True if the order is no longer open after this report. */
    public boolean isTerminal() {
        return type == ExecType.FILL || type == ExecType.CANCELED || type == ExecType.REJECT;
    }
}
