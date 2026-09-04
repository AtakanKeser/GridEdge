package com.gridedge.simulation;

import com.gridedge.engine.EngineStats;
import java.util.List;

/**
 * Outcome of a simulation run.
 *
 * @param stats        counters of the trading engine
 * @param instruments  final state per instrument, by instrument id
 * @param checksum     checksum of books, trades and positions (see {@code StateChecksum})
 * @param elapsedNanos wall-clock time of the run (the only non-deterministic field)
 */
public record SimulationResult(EngineStats stats, List<InstrumentResult> instruments, long checksum,
                               long elapsedNanos) {

    public SimulationResult {
        instruments = List.copyOf(instruments);
    }

    /** Sum of our positions over all instruments, in MWh. */
    public long netPosition() {
        return instruments.stream().mapToLong(InstrumentResult::position).sum();
    }

    /** Our realized PnL over all instruments, in euro cents. */
    public long realizedPnlCents() {
        return instruments.stream().mapToLong(InstrumentResult::realizedPnlCents).sum();
    }

    /** Market events processed per second. */
    public double eventsPerSecond() {
        return elapsedNanos == 0 ? 0 : stats.marketEvents() * 1e9 / elapsedNanos;
    }
}
