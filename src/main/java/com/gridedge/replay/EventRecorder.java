package com.gridedge.replay;

import com.gridedge.exchange.OrderRequest;
import com.gridedge.marketdata.MarketDataEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Records, in order, every request that enters the exchange (new orders, cancels, modifies) and
 * every market-data event it publishes. Each entry gets a sequence number and a timestamp.
 *
 * <p>The requests alone are enough to rebuild the complete state, because the exchange is
 * deterministic (see {@link ReplayEngine}). The market data is kept to check that a replay
 * publishes exactly the same feed.
 */
public final class EventRecorder {

    private final LongSupplier clock;
    private final List<RecordedEvent> events = new ArrayList<>();
    private long lastSequence;

    /** Recorder that timestamps events with {@link System#nanoTime()}. */
    public EventRecorder() {
        this(System::nanoTime);
    }

    public EventRecorder(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void recordRequest(OrderRequest request) {
        events.add(new RecordedEvent.Request(++lastSequence, clock.getAsLong(), request));
    }

    public void recordMarketData(MarketDataEvent event) {
        events.add(new RecordedEvent.MarketData(++lastSequence, clock.getAsLong(), event));
    }

    /** Everything recorded so far, in order. */
    public List<RecordedEvent> events() {
        return Collections.unmodifiableList(events);
    }

    public int size() {
        return events.size();
    }
}
