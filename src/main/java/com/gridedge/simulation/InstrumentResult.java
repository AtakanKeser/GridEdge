package com.gridedge.simulation;

/**
 * Final state of one instrument after a simulation.
 *
 * @param instrumentId      instrument id
 * @param symbol            instrument symbol
 * @param position          our final position in MWh
 * @param realizedPnlCents  our realized PnL in euro cents
 * @param bestBid           final best bid in ticks (NO_PRICE if none)
 * @param bestAsk           final best ask in ticks (NO_PRICE if none)
 * @param restingOrders     orders left in the exchange book
 */
public record InstrumentResult(
        int instrumentId,
        String symbol,
        long position,
        long realizedPnlCents,
        long bestBid,
        long bestAsk,
        int restingOrders) {
}
