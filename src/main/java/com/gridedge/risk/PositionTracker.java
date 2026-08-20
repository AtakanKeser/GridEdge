package com.gridedge.risk;

import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Side;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Positions and PnL per instrument, built from our own fills.
 *
 * <ul>
 *   <li>A BUY fill increases the position, a SELL fill decreases it (negative = short).</li>
 *   <li>The cost of the open position follows the average-cost method, which splits PnL into a
 *       realized part (closed quantity) and an unrealized part (open position marked to a price).</li>
 * </ul>
 * PnL is expressed in ticks × MWh, which is euro cents.
 */
public final class PositionTracker {

    private final Map<Integer, Position> positions = new TreeMap<>();

    /** Applies one of our fills. */
    public void onFill(int instrumentId, Side side, long quantity, long priceTicks) {
        long signedQuantity = side == Side.BUY ? quantity : -quantity;
        stateOf(instrumentId).apply(signedQuantity, priceTicks);
    }

    /** Applies the report if it is a fill and ignores every other report. */
    public void onExecutionReport(ExecutionReport report) {
        if (report.isFill()) {
            onFill(report.instrumentId(), report.side(), report.lastQuantity(), report.lastPriceTicks());
        }
    }

    /** Signed position in MWh: positive when long, negative when short. */
    public long position(int instrumentId) {
        Position position = positions.get(instrumentId);
        return position == null ? 0 : position.quantity;
    }

    /** PnL locked in by closing positions, in euro cents. */
    public long realizedPnl(int instrumentId) {
        Position position = positions.get(instrumentId);
        return position == null ? 0 : position.realizedPnl;
    }

    /** PnL of the open position if it were closed at {@code markPriceTicks}, in euro cents. */
    public long unrealizedPnl(int instrumentId, long markPriceTicks) {
        Position position = positions.get(instrumentId);
        return position == null ? 0 : position.quantity * markPriceTicks - position.openCost;
    }

    /** Total MWh bought and sold. */
    public long tradedVolume(int instrumentId) {
        Position position = positions.get(instrumentId);
        return position == null ? 0 : position.volume;
    }

    /** Ids of every instrument we traded, in ascending order. */
    public Set<Integer> instruments() {
        return positions.keySet();
    }

    private Position stateOf(int instrumentId) {
        return positions.computeIfAbsent(instrumentId, id -> new Position());
    }

    /** Position of one instrument. */
    private static final class Position {

        long quantity;    // signed MWh
        long openCost;    // signed cost of the open position in ticks × MWh
        long realizedPnl; // ticks × MWh
        long volume;      // MWh traded in total

        void apply(long signedQuantity, long priceTicks) {
            volume += Math.abs(signedQuantity);
            boolean reducesPosition = quantity != 0 && Long.signum(quantity) != Long.signum(signedQuantity);
            if (reducesPosition) {
                long closing = Math.min(Math.abs(signedQuantity), Math.abs(quantity));
                long closedPosition = Long.signum(quantity) * closing;
                // Average cost: the closed part takes its proportional share of the open cost.
                // Integer division may leave a sub-cent remainder in the open cost, never in the total PnL.
                long closedCost = Math.multiplyExact(openCost, closing) / Math.abs(quantity);
                realizedPnl += closedPosition * priceTicks - closedCost;
                openCost -= closedCost;
                quantity -= closedPosition;
                signedQuantity += closedPosition; // what is left of the fill opens a new position
            }
            quantity += signedQuantity;
            openCost += signedQuantity * priceTicks;
        }
    }
}
