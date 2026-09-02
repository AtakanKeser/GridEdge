package com.gridedge.replay;

import com.gridedge.exchange.OrderRequest;
import com.gridedge.marketdata.MarketDataEvent;
import java.util.Objects;

/**
 * One entry of a recording: something that entered or left the exchange, with the recorder's
 * sequence number and the time it was recorded.
 */
public sealed interface RecordedEvent permits RecordedEvent.Request, RecordedEvent.MarketData {

    /** Position in the recording, starting at 1. */
    long sequence();

    /** When the event was recorded, from the recorder's clock. */
    long timestampNanos();

    /** A request (new order, cancel or modify) that entered the exchange. */
    record Request(long sequence, long timestampNanos, OrderRequest request) implements RecordedEvent {
        public Request {
            Objects.requireNonNull(request, "request");
        }
    }

    /** A market-data event the exchange published. */
    record MarketData(long sequence, long timestampNanos, MarketDataEvent event) implements RecordedEvent {
        public MarketData {
            Objects.requireNonNull(event, "event");
        }
    }
}
