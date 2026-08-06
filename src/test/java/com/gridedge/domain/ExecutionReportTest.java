package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExecutionReportTest {

    private final Order buy = new Order(11, 7, 100, 1, Side.BUY, 4_980, 10);

    @Test
    void ackCarriesTheOrderDetails() {
        ExecutionReport ack = ExecutionReport.ack(buy);

        assertEquals(ExecType.ACK, ack.type());
        assertEquals(11, ack.orderId());
        assertEquals(100, ack.clientOrderId());
        assertEquals(7, ack.traderId());
        assertEquals(10, ack.leavesQuantity());
        assertFalse(ack.isTerminal());
    }

    @Test
    void partialFillLeavesTheRestOpen() {
        buy.fill(4);
        Trade trade = new Trade(1, 1, 11, 12, Side.SELL, 4_975, 4);

        ExecutionReport report = ExecutionReport.fill(buy, trade);

        assertEquals(ExecType.PARTIAL_FILL, report.type());
        assertEquals(4, report.lastQuantity());
        assertEquals(4_975, report.lastPriceTicks());
        assertEquals(6, report.leavesQuantity());
        assertTrue(report.isFill());
        assertFalse(report.isTerminal());
    }

    @Test
    void completeFillIsTerminal() {
        buy.fill(10);
        Trade trade = new Trade(2, 1, 11, 12, Side.BUY, 4_980, 10);

        ExecutionReport report = ExecutionReport.fill(buy, trade);

        assertEquals(ExecType.FILL, report.type());
        assertEquals(0, report.leavesQuantity());
        assertTrue(report.isTerminal());
    }

    @Test
    void rejectCarriesTheReason() {
        ExecutionReport reject = ExecutionReport.reject(7, 100, 1, Side.BUY, 4_980, RejectReason.INVALID_QUANTITY);

        assertEquals(ExecType.REJECT, reject.type());
        assertEquals(RejectReason.INVALID_QUANTITY, reject.rejectReason());
        assertTrue(reject.isTerminal());
    }

    @Test
    void cancelLeavesNothingOpen() {
        ExecutionReport canceled = ExecutionReport.canceled(buy);

        assertEquals(ExecType.CANCELED, canceled.type());
        assertEquals(0, canceled.leavesQuantity());
        assertTrue(canceled.isTerminal());
    }
}
