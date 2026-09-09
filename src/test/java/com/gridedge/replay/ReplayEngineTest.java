package com.gridedge.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.engine.TradingEngine;
import com.gridedge.marketdata.MarketDataType;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.SimulationConfig;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ReplayEngineTest {

    private static final SimulationConfig CONFIG = SimulationConfig.defaults(2026, 20_000);

    private static TradingEngine original;
    private static List<RecordedEvent> recording;

    @BeforeAll
    static void recordARun() {
        original = new TradingEngine(CONFIG.engineConfig());
        EventRecorder recorder = new EventRecorder();
        original.recordTo(recorder);
        MarketEventGenerator generator = new MarketEventGenerator(CONFIG.seed(), CONFIG.instruments(), CONFIG.participants());
        for (int i = 0; i < CONFIG.events(); i++) {
            original.onMarketEvent(generator.next());
        }
        recording = recorder.events();
    }

    @Test
    void replayRebuildsExactlyTheStateOfTheOriginalRun() {
        ReplayResult replay = replay(recording);

        assertEquals(original.checksum(), replay.checksum());
        assertEquals(original.stats().trades(), replay.trades());
        assertEquals(original.stats().requests(), replay.requests());
        for (var instrument : CONFIG.engineConfig().instruments()) {
            assertEquals(original.positions().position(instrument.id()), replay.positions().get(instrument.id()));
        }
    }

    @Test
    void replayPublishesTheRecordedMarketData() {
        ReplayResult replay = replay(recording);

        assertTrue(replay.feedEvents() > 20_000, "feed events: " + replay.feedEvents());
        assertTrue(replay.feedMatches());
    }

    @Test
    void replayingTwiceGivesTheSameChecksum() {
        assertEquals(replay(recording).checksum(), replay(recording).checksum());
    }

    @Test
    void droppingARequestThatTradedChangesTheChecksum() {
        List<RecordedEvent> tampered = new ArrayList<>(recording);
        tampered.remove(indexOfFirstRequestThatTraded(tampered));

        ReplayResult replay = replay(tampered);

        assertNotEquals(original.checksum(), replay.checksum());
        assertFalse(replay.feedMatches());
    }

    /** The first request whose market data contains a trade. */
    private static int indexOfFirstRequestThatTraded(List<RecordedEvent> events) {
        int lastRequest = -1;
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i) instanceof RecordedEvent.Request) {
                lastRequest = i;
            } else if (events.get(i) instanceof RecordedEvent.MarketData data
                    && data.event().type() == MarketDataType.TRADE) {
                return lastRequest;
            }
        }
        throw new AssertionError("the recording has no trades");
    }

    private static ReplayResult replay(List<RecordedEvent> events) {
        return ReplayEngine.replay(events, CONFIG.engineConfig().instruments(), CONFIG.bookType()::create,
                TradingEngine.STRATEGY_TRADER_ID);
    }
}
