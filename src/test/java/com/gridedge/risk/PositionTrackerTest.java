package com.gridedge.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gridedge.domain.ExecType;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Prices;
import com.gridedge.domain.RejectReason;
import com.gridedge.domain.Side;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PositionTrackerTest {

    private static final int DK1 = 1;
    private static final int DE = 3;

    private final PositionTracker positions = new PositionTracker();

    @Test
    void buyFillsIncreaseAndSellFillsDecreaseThePosition() {
        positions.onFill(DK1, Side.BUY, 10, ticks("50.00"));
        positions.onFill(DK1, Side.SELL, 4, ticks("51.00"));

        assertEquals(6, positions.position(DK1));
        assertEquals(14, positions.tradedVolume(DK1));
    }

    @Test
    void closingPartOfALongRealizesPnlAtTheAverageCost() {
        positions.onFill(DK1, Side.BUY, 5, ticks("50.00"));
        positions.onFill(DK1, Side.BUY, 5, ticks("52.00")); // average cost 51.00

        positions.onFill(DK1, Side.SELL, 4, ticks("55.00"));

        assertEquals(6, positions.position(DK1));
        assertEquals(4 * ticks("4.00"), positions.realizedPnl(DK1));
        assertEquals(6 * ticks("4.00"), positions.unrealizedPnl(DK1, ticks("55.00")));
    }

    @Test
    void buyingBackAShortRealizesPnl() {
        positions.onFill(DK1, Side.SELL, 10, ticks("50.00"));

        positions.onFill(DK1, Side.BUY, 4, ticks("45.00"));

        assertEquals(-6, positions.position(DK1));
        assertEquals(4 * ticks("5.00"), positions.realizedPnl(DK1));
        assertEquals(6 * ticks("5.00"), positions.unrealizedPnl(DK1, ticks("45.00")));
    }

    @Test
    void aFillLargerThanThePositionFlipsIt() {
        positions.onFill(DK1, Side.BUY, 6, ticks("50.00"));

        positions.onFill(DK1, Side.SELL, 10, ticks("60.00"));

        assertEquals(-4, positions.position(DK1));
        assertEquals(6 * ticks("10.00"), positions.realizedPnl(DK1));
        // The new short of 4 MWh was opened at 60.00, so it is flat at that price.
        assertEquals(0, positions.unrealizedPnl(DK1, ticks("60.00")));
    }

    @Test
    void pnlWorksWithNegativePrices() {
        positions.onFill(DE, Side.BUY, 10, ticks("-5.00")); // paid to take power

        positions.onFill(DE, Side.SELL, 10, ticks("2.00"));

        assertEquals(0, positions.position(DE));
        assertEquals(10 * ticks("7.00"), positions.realizedPnl(DE));
    }

    @Test
    void flatPositionHasNoUnrealizedPnl() {
        positions.onFill(DK1, Side.BUY, 3, ticks("50.00"));
        positions.onFill(DK1, Side.SELL, 3, ticks("50.00"));

        assertEquals(0, positions.unrealizedPnl(DK1, ticks("80.00")));
        assertEquals(0, positions.realizedPnl(DK1));
    }

    @Test
    void onlyFillReportsChangeThePosition() {
        positions.onExecutionReport(report(ExecType.ACK, 0));
        positions.onExecutionReport(report(ExecType.PARTIAL_FILL, 3));
        positions.onExecutionReport(report(ExecType.CANCELED, 0));

        assertEquals(3, positions.position(DK1));
    }

    @Test
    void keepsInstrumentsApart() {
        positions.onFill(DE, Side.SELL, 2, ticks("10.00"));
        positions.onFill(DK1, Side.BUY, 5, ticks("40.00"));

        assertEquals(5, positions.position(DK1));
        assertEquals(-2, positions.position(DE));
        assertEquals(0, positions.position(99));
        assertEquals(Set.of(DK1, DE), positions.instruments());
    }

    private static long ticks(String euros) {
        return Prices.toTicks(euros);
    }

    private static ExecutionReport report(ExecType type, long lastQuantity) {
        return new ExecutionReport(type, 1, 1, 1, DK1, Side.BUY, 5_000, lastQuantity, 5_000,
                0, 1, RejectReason.NONE);
    }
}
