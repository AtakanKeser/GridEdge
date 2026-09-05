package com.gridedge.benchmark;

import com.gridedge.book.MatchListener;
import com.gridedge.book.MatchingEngine;
import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Order;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

/**
 * Matching engine throughput and latency on a realistic order flow: every operation is either a
 * new limit order (passive or aggressive) or a cancel, taken from a pre-generated {@link OrderFlow}.
 *
 * <p>Throughput mode reports operations per second; sample-time mode reports the latency
 * distribution of single operations (p50, p99, p99.9 ...).
 */
@State(Scope.Thread)
@BenchmarkMode({Mode.Throughput, Mode.SampleTime})
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class MatchingEngineBenchmark {

    private static final OrderFlow FLOW = OrderFlow.generate(42, 1 << 20, 5_000, 20, 2_000);

    private MatchingEngine engine;
    private int cursor;
    private long idOffset; // shifts the ids of every pass over the flow so they stay unique

    @Setup(Level.Iteration)
    public void newEngine() {
        engine = new MatchingEngine(1, new TreeMapOrderBook(), new IdGenerator(1), MatchListener.NONE);
        cursor = 0;
        idOffset = 0;
    }

    @Benchmark
    public Object processOrder() {
        int i = cursor;
        Object result = null;
        if (FLOW.type[i] == OrderFlow.NEW) {
            long id = idOffset + FLOW.orderId[i];
            Order order = new Order(id, 1, id, 1, FLOW.side[i], FLOW.price[i], FLOW.quantity[i]);
            engine.submit(order);
            result = order;
        } else {
            result = engine.cancel(idOffset + FLOW.orderId[i]); // null if it already traded
        }
        if (++cursor == FLOW.size) {
            cursor = 0; // the flow ends with an empty book, so we can start over
            idOffset += FLOW.idsPerLap;
        }
        return result;
    }
}
