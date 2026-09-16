package com.gridedge.engine;

/**
 * Counters of a trading engine.
 *
 * @param marketEvents   market events fed into the engine (other participants' requests)
 * @param requests       requests processed by the exchange, market events and our own orders
 * @param trades         trades on all instruments
 * @param tradedVolume   MWh traded on all instruments
 * @param strategyOrders orders our strategies sent after passing risk
 * @param riskRejects    orders our risk engine stopped
 * @param feedGaps       sequence gaps (lost market-data messages) our gateway detected
 * @param recoveries     stale books rebuilt from a snapshot
 */
public record EngineStats(
        long marketEvents,
        long requests,
        long trades,
        long tradedVolume,
        long strategyOrders,
        long riskRejects,
        long feedGaps,
        long recoveries) {
}
