package com.gridedge.benchmark;

import com.gridedge.book.BookType;
import com.gridedge.book.OrderBook;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import com.gridedge.simulation.SplitMix64;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Cost of the basic order book operations on a book that already holds {@link #RESTING} orders
 * spread over 100 price levels per side, for both implementations and both liquidity profiles.
 *
 * <p>{@code add} and {@code cancel} work on batches of {@link #BATCH} orders so the per-invocation
 * setup (removing or re-adding the batch) is negligible and stays outside the measurement. The
 * batch goes to random existing levels and is cancelled in random order, so most cancels unlink a
 * node from the middle of a queue.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class OrderBookBenchmark {

    static final int RESTING = 10_000;
    static final int BATCH = 1_000;
    static final long MID = 5_000;
    static final int LEVELS_PER_SIDE = 100;

    /** A book with resting orders plus a batch of extra orders that is not in the book yet. */
    @State(Scope.Thread)
    public static class BookState {
        @Param({"TREE_MAP", "PRICE_LADDER"})
        public BookType bookType;

        @Param({"DENSE", "SPARSE"})
        public Liquidity liquidity;

        OrderBook book;
        Order[] batch;
        Order[] cancelOrder;

        @Setup(Level.Trial)
        public void fill() {
            SplitMix64 random = new SplitMix64(7);
            book = bookType.create();
            for (int i = 0; i < RESTING; i++) {
                book.add(randomOrder(random, i + 1, liquidity.tickGap));
            }
            batch = new Order[BATCH];
            for (int i = 0; i < BATCH; i++) {
                batch[i] = randomOrder(random, RESTING + i + 1, liquidity.tickGap);
            }
            cancelOrder = batch.clone();
            for (int i = BATCH - 1; i > 0; i--) { // Fisher-Yates shuffle
                int j = random.nextInt(i + 1);
                Order swap = cancelOrder[i];
                cancelOrder[i] = cancelOrder[j];
                cancelOrder[j] = swap;
            }
        }

        private static Order randomOrder(SplitMix64 random, long id, int tickGap) {
            boolean buy = random.nextInt(2) == 0;
            long offset = (long) random.between(1, LEVELS_PER_SIDE) * tickGap;
            long price = buy ? MID - offset : MID + offset;
            return new Order(id, 1, id, 1, buy ? Side.BUY : Side.SELL, price, random.between(1, 20));
        }
    }

    /** Before each invocation the batch is removed, so {@code add} always inserts it fresh. */
    @State(Scope.Thread)
    public static class AddState extends BookState {
        @Setup(Level.Invocation)
        public void removeBatch() {
            for (Order order : batch) {
                book.remove(order.orderId());
            }
        }
    }

    /** Before each invocation the batch is added, so {@code cancel} always finds it. */
    @State(Scope.Thread)
    public static class CancelState extends BookState {
        @Setup(Level.Invocation)
        public void addBatch() {
            for (Order order : batch) {
                if (!book.contains(order.orderId())) {
                    book.add(order);
                }
            }
        }
    }

    @Benchmark
    @OperationsPerInvocation(BATCH)
    public void add(AddState state) {
        for (Order order : state.batch) {
            state.book.add(order);
        }
    }

    @Benchmark
    @OperationsPerInvocation(BATCH)
    public void cancel(CancelState state, Blackhole blackhole) {
        for (Order order : state.cancelOrder) {
            blackhole.consume(state.book.remove(order.orderId()));
        }
    }

    @Benchmark
    public void bestBidAndAsk(BookState state, Blackhole blackhole) {
        blackhole.consume(state.book.bestBid());
        blackhole.consume(state.book.bestAsk());
    }
}
