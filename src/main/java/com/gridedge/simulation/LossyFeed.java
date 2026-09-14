package com.gridedge.simulation;

import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.marketdata.MarketDataListener;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Simulates an unreliable network between the exchange and the market-data gateway by dropping
 * events at random, like lost UDP multicast packets.
 *
 * <p>Every instrument has its own seeded random stream, so which events are lost depends only on
 * the seed and on that instrument's own events - not on how instruments are interleaved or spread
 * over threads.
 */
public final class LossyFeed implements MarketDataListener {

    private final MarketDataListener downstream;
    private final long seed;
    private final int lossPerMillion; // probability of losing an event, in parts per million
    private final Map<Integer, SplitMix64> randomByInstrument = new HashMap<>();
    private long dropped;

    /**
     * @param lossRate probability of losing each event, e.g. 0.001 for one in a thousand
     */
    public LossyFeed(MarketDataListener downstream, double lossRate, long seed) {
        if (lossRate < 0 || lossRate > 1) {
            throw new IllegalArgumentException("loss rate must be between 0 and 1: " + lossRate);
        }
        this.downstream = Objects.requireNonNull(downstream, "downstream");
        this.lossPerMillion = (int) Math.round(lossRate * 1_000_000);
        this.seed = seed;
    }

    @Override
    public void onMarketData(MarketDataEvent event) {
        SplitMix64 random = randomByInstrument.computeIfAbsent(event.instrumentId(),
                id -> new SplitMix64(seed * 31 + id));
        if (random.nextInt(1_000_000) < lossPerMillion) {
            dropped++;
            return;
        }
        downstream.onMarketData(event);
    }

    /** Number of events lost so far. */
    public long dropped() {
        return dropped;
    }
}
