package com.gridedge.benchmark;

import com.gridedge.domain.Side;
import com.gridedge.simulation.SplitMix64;
import java.util.ArrayList;
import java.util.List;

/**
 * A pre-generated, deterministic stream of order book operations for the matching benchmarks.
 *
 * <p>It contains passive orders around a mid price that wanders slowly, aggressive orders that
 * trade, and cancels. Generating everything up front keeps random numbers out of the measurement.
 *
 * <p>The generator remembers at most {@code maxLive} orders; when that is reached it cancels one of
 * them first, which bounds the size of the book. The stream ends by cancelling everything still
 * remembered, so the book is empty again when a benchmark wraps around to the start.
 */
final class OrderFlow {

    static final byte NEW = 0;
    static final byte CANCEL = 1;

    final byte[] type;
    final Side[] side;
    final long[] price;
    final long[] quantity;
    final long[] orderId;   // id of the new order, or id of the order to cancel
    final int size;
    final long idsPerLap;   // ids used by one pass over the stream

    private OrderFlow(int size, long idsPerLap) {
        this.type = new byte[size];
        this.side = new Side[size];
        this.price = new long[size];
        this.quantity = new long[size];
        this.orderId = new long[size];
        this.size = size;
        this.idsPerLap = idsPerLap;
    }

    /**
     * @param seed      random seed
     * @param newOrders number of new orders in the stream
     * @param midTicks  starting mid price
     * @param spread    passive orders rest up to this many ticks away from the mid
     * @param maxLive   largest number of orders the flow keeps alive
     */
    static OrderFlow generate(long seed, int newOrders, long midTicks, int spread, int maxLive) {
        SplitMix64 random = new SplitMix64(seed);
        List<long[]> ops = new ArrayList<>(); // {type, side, price, quantity, orderId}
        List<Long> live = new ArrayList<>();
        long nextId = 1;
        long mid = midTicks;
        for (int i = 0; i < newOrders; i++) {
            if (live.size() >= maxLive || (!live.isEmpty() && random.percent(20))) {
                ops.add(new long[] {CANCEL, 0, 0, 0, removeRandom(live, random)});
            }
            // A bounded random walk keeps the mid price near its start.
            mid += random.nextInt(2) == 0 ? -1 : 1;
            mid = Math.max(midTicks - 200, Math.min(midTicks + 200, mid));
            int sideIndex = random.nextInt(2);
            boolean buy = sideIndex == 0;
            boolean aggressive = random.percent(25);
            long offset = aggressive ? -random.between(1, spread) : random.between(1, spread);
            long orderPrice = buy ? mid - offset : mid + offset;
            ops.add(new long[] {NEW, sideIndex, orderPrice, random.between(1, 20), nextId});
            live.add(nextId++);
        }
        for (long id : live) {
            ops.add(new long[] {CANCEL, 0, 0, 0, id});
        }

        OrderFlow flow = new OrderFlow(ops.size(), nextId - 1);
        fillArrays(flow, ops);
        return flow;
    }

    /** Removes a random element in O(1) by moving the last element into its place. */
    private static long removeRandom(List<Long> list, SplitMix64 random) {
        int index = random.nextInt(list.size());
        long removed = list.get(index);
        list.set(index, list.get(list.size() - 1));
        list.remove(list.size() - 1);
        return removed;
    }

    private static void fillArrays(OrderFlow flow, List<long[]> ops) {
        for (int i = 0; i < ops.size(); i++) {
            long[] op = ops.get(i);
            flow.type[i] = (byte) op[0];
            flow.side[i] = op[1] == 0 ? Side.BUY : Side.SELL;
            flow.price[i] = op[2];
            flow.quantity[i] = op[3];
            flow.orderId[i] = op[4];
        }
    }
}
