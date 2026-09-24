package com.gridedge.benchmark;

import com.gridedge.book.BookType;
import com.gridedge.engine.TradingEngine;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.SimulationConfig;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

/**
 * The whole hot path at once: one market event through the trading engine - exchange, matching,
 * market data, local books, strategy, risk and order gateway, including everything the strategy
 * sends in reaction. The events are generated up front, so the generator is not measured.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class TradingEngineBenchmark {

    private static final int EVENTS = 2_000_000;

    @Param({"TREE_MAP", "PRICE_LADDER"})
    public BookType bookType;

    private SimulationConfig config;
    private OrderRequest[] events;
    private TradingEngine engine;
    private int cursor;

    @Setup(Level.Trial)
    public void generateEvents() {
        config = SimulationConfig.defaults(42, EVENTS).withBookType(bookType);
        MarketEventGenerator generator = new MarketEventGenerator(config.seed(), config.instruments(), config.participants());
        events = new OrderRequest[EVENTS];
        for (int i = 0; i < EVENTS; i++) {
            events[i] = generator.next();
        }
    }

    @Setup(Level.Iteration)
    public void newEngine() {
        engine = new TradingEngine(config.engineConfig());
        cursor = 0;
    }

    @Benchmark
    public TradingEngine processMarketEvent() {
        if (cursor == EVENTS) {
            newEngine(); // the stream only makes sense from the start, with a fresh engine
        }
        engine.onMarketEvent(events[cursor++]);
        return engine;
    }
}
