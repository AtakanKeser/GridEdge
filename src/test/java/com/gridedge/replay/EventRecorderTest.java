package com.gridedge.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gridedge.domain.Side;
import com.gridedge.engine.TradingEngine;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.SimulationConfig;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class EventRecorderTest {

    @Test
    void recordsRequestsAndMarketDataInArrivalOrder() {
        AtomicLong clock = new AtomicLong(1_000);
        EventRecorder recorder = new EventRecorder(() -> clock.getAndAdd(10));
        NewOrderRequest order = new NewOrderRequest(7, 1, 1, Side.BUY, 4_980, 10);
        MarketDataEvent added = MarketDataEvent.add(1, 1, 1_000_000_001L, Side.BUY, 4_980, 10);
        CancelRequest cancel = new CancelRequest(7, 1, 1);

        recorder.recordRequest(order);
        recorder.recordMarketData(added);
        recorder.recordRequest(cancel);

        assertEquals(List.of(
                new RecordedEvent.Request(1, 1_000, order),
                new RecordedEvent.MarketData(2, 1_010, added),
                new RecordedEvent.Request(3, 1_020, cancel)), recorder.events());
    }

    @Test
    void recordingIsReadOnlyFromOutside() {
        EventRecorder recorder = new EventRecorder();
        recorder.recordRequest(new CancelRequest(7, 1, 1));

        assertThrows(UnsupportedOperationException.class, () -> recorder.events().clear());
    }

    @Test
    void engineRecordsEveryRequestAndEveryFeedEvent() {
        SimulationConfig config = SimulationConfig.defaults(11, 2_000);
        TradingEngine engine = new TradingEngine(config.engineConfig());
        EventRecorder recorder = new EventRecorder();
        engine.recordTo(recorder);
        MarketEventGenerator generator = new MarketEventGenerator(config.seed(), config.instruments(), config.participants());

        for (int i = 0; i < 2_000; i++) {
            engine.onMarketEvent(generator.next());
        }

        long requests = recorder.events().stream().filter(RecordedEvent.Request.class::isInstance).count();
        long feedEvents = recorder.events().stream().filter(RecordedEvent.MarketData.class::isInstance).count();
        assertEquals(engine.stats().requests(), requests);
        assertEquals(engine.instruments().stream().mapToLong(i -> engine.lastMarketDataSequence(i.id())).sum(),
                feedEvents);
        assertInstanceOf(RecordedEvent.Request.class, recorder.events().get(0));
        for (int i = 0; i < recorder.size(); i++) {
            assertEquals(i + 1, recorder.events().get(i).sequence());
        }
    }
}
