package com.gridedge.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.Side;
import com.gridedge.marketdata.MarketDataEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LossyFeedTest {

    @Test
    void dropsRoughlyTheConfiguredShareOfEvents() {
        List<MarketDataEvent> delivered = new ArrayList<>();
        LossyFeed feed = new LossyFeed(delivered::add, 0.01, 42);

        for (int sequence = 1; sequence <= 100_000; sequence++) {
            feed.onMarketData(MarketDataEvent.delete(1, sequence, sequence, Side.BUY, 5_000));
        }

        assertTrue(feed.dropped() > 800 && feed.dropped() < 1_200, "dropped " + feed.dropped());
        assertEquals(100_000 - feed.dropped(), delivered.size());
    }

    @Test
    void lossDependsOnlyOnTheSeedAndTheInstrumentsOwnEvents() {
        List<Long> interleaved = droppedSequencesOfInstrument1(true);
        List<Long> alone = droppedSequencesOfInstrument1(false);

        assertEquals(alone, interleaved);
    }

    @Test
    void zeroLossDeliversEverything() {
        List<MarketDataEvent> delivered = new ArrayList<>();
        LossyFeed feed = new LossyFeed(delivered::add, 0, 1);

        for (int sequence = 1; sequence <= 1_000; sequence++) {
            feed.onMarketData(MarketDataEvent.delete(1, sequence, sequence, Side.BUY, 5_000));
        }

        assertEquals(1_000, delivered.size());
    }

    @Test
    void rejectsImpossibleRates() {
        assertThrows(IllegalArgumentException.class, () -> new LossyFeed(event -> { }, 1.5, 1));
    }

    /** Sequences of instrument 1 that arrive, with or without instrument 2 events in between. */
    private static List<Long> droppedSequencesOfInstrument1(boolean withOtherInstrument) {
        List<Long> arrived = new ArrayList<>();
        LossyFeed feed = new LossyFeed(event -> {
            if (event.instrumentId() == 1) {
                arrived.add(event.sequence());
            }
        }, 0.05, 7);
        for (int sequence = 1; sequence <= 10_000; sequence++) {
            feed.onMarketData(MarketDataEvent.delete(1, sequence, sequence, Side.BUY, 5_000));
            if (withOtherInstrument) {
                feed.onMarketData(MarketDataEvent.delete(2, sequence, sequence, Side.BUY, 5_000));
            }
        }
        return arrived;
    }
}
