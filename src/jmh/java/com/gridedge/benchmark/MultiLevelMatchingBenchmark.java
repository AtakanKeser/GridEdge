package com.gridedge.benchmark;

import com.gridedge.book.MatchListener;
import com.gridedge.book.MatchingEngine;
import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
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
 * One aggressive BUY order that sweeps {@code levels} ask levels with {@link #ORDERS_PER_LEVEL}
 * orders each. Before every invocation the asks are put back, outside the measurement.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class MultiLevelMatchingBenchmark {

    static final int ORDERS_PER_LEVEL = 4;
    static final long ORDER_QUANTITY = 5;
    static final long BEST_ASK = 5_001;

    @Param({"1", "5", "20"})
    public int levels;

    private MatchingEngine engine;
    private long nextId = 1;

    @Setup(Level.Trial)
    public void createEngine() {
        engine = new MatchingEngine(1, new TreeMapOrderBook(), new IdGenerator(1), MatchListener.NONE);
    }

    @Setup(Level.Invocation)
    public void restoreAsks() {
        for (int level = 0; level < levels; level++) {
            for (int i = 0; i < ORDERS_PER_LEVEL; i++) {
                long id = nextId++;
                engine.submit(new Order(id, 2, id, 1, Side.SELL, BEST_ASK + level, ORDER_QUANTITY));
            }
        }
    }

    @Benchmark
    public Order sweep() {
        long id = nextId++;
        long quantity = levels * ORDERS_PER_LEVEL * ORDER_QUANTITY;
        Order buy = new Order(id, 1, id, 1, Side.BUY, BEST_ASK + levels - 1, quantity);
        engine.submit(buy); // trades with every resting ask and leaves the book empty
        return buy;
    }
}
