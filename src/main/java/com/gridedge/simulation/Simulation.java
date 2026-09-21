package com.gridedge.simulation;

import com.gridedge.book.BookView;
import com.gridedge.domain.Instrument;
import com.gridedge.engine.TradingEngine;
import com.gridedge.replay.EventRecorder;
import com.gridedge.risk.PositionTracker;
import java.util.ArrayList;
import java.util.List;

/** Runs a deterministic simulation: generated market events through a single trading engine. */
public final class Simulation {

    private Simulation() {
    }

    public static SimulationResult run(SimulationConfig config) {
        return run(config, null);
    }

    /** Runs a simulation and records every request and feed event into {@code recorder} (if not null). */
    public static SimulationResult run(SimulationConfig config, EventRecorder recorder) {
        TradingEngine engine = new TradingEngine(config.engineConfig());
        if (recorder != null) {
            engine.recordTo(recorder);
        }
        MarketEventGenerator generator =
                new MarketEventGenerator(config.seed(), config.instruments(), config.participants());

        long start = System.nanoTime();
        for (long i = 0; i < config.events(); i++) {
            engine.onMarketEvent(generator.next());
        }
        long elapsedNanos = System.nanoTime() - start;
        engine.completeRecoveries(); // snapshots still in flight: local books catch up, no more trading
        return resultOf(engine, elapsedNanos);
    }

    /** Collects the final state of an engine. */
    public static SimulationResult resultOf(TradingEngine engine, long elapsedNanos) {
        List<InstrumentResult> instruments = new ArrayList<>();
        for (Instrument instrument : engine.instruments()) {
            instruments.add(instrumentResult(engine, instrument));
        }
        return new SimulationResult(engine.stats(), instruments, engine.checksum(), elapsedNanos);
    }

    /** Final state of one instrument owned by {@code engine}. */
    public static InstrumentResult instrumentResult(TradingEngine engine, Instrument instrument) {
        int id = instrument.id();
        PositionTracker positions = engine.positions();
        BookView book = engine.exchangeBook(id);
        return new InstrumentResult(id, instrument.symbol(), positions.position(id), positions.realizedPnl(id),
                book.bestBid(), book.bestAsk(), book.orderCount());
    }
}
