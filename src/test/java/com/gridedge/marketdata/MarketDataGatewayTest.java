package com.gridedge.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.book.BookView;
import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.ModifyRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.SimulatedExchange;
import com.gridedge.testutil.Books;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MarketDataGatewayTest {

    private static final int DK1 = 1;
    private static final int DK2 = 2;

    private final MarketDataGateway gateway = new MarketDataGateway(TreeMapOrderBook::new);
    private final List<Integer> updatedInstruments = new ArrayList<>();

    @BeforeEach
    void subscribe() {
        gateway.subscribe(DK1);
        gateway.subscribe(DK2);
        gateway.setListener((instrumentId, book) -> updatedInstruments.add(instrumentId));
    }

    @Test
    void appliesAddModifyAndDelete() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.SELL, 5_000, 5));
        gateway.onMarketData(MarketDataEvent.trade(DK1, 3, 11, Side.SELL, 4_980, 4));
        gateway.onMarketData(MarketDataEvent.modify(DK1, 4, 11, Side.BUY, 4_980, 6));
        gateway.onMarketData(MarketDataEvent.delete(DK1, 5, 12, Side.SELL, 5_000));

        BookView book = gateway.book(DK1);
        assertEquals(6, book.quantityAt(Side.BUY, 4_980));
        assertFalse(book.contains(12));
        assertEquals(5, gateway.lastSequence(DK1));
    }

    @Test
    void producesATopOfBookSnapshot() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.BUY, 4_980, 5));
        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.SELL, 5_000, 7));
        gateway.onMarketData(MarketDataEvent.add(DK1, 4, 14, Side.SELL, 5_100, 1));

        TopOfBook top = gateway.topOfBook(DK1);

        assertEquals(new TopOfBook(DK1, 4, 4_980, 15, 5_000, 7, Prices.NO_PRICE), top);
        assertEquals(4_990, top.midPriceTicks());
    }

    @Test
    void topOfBookRemembersTheLastTradePrice() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.SELL, 5_000, 10));
        gateway.onMarketData(MarketDataEvent.trade(DK1, 2, 11, Side.BUY, 5_000, 10));
        gateway.onMarketData(MarketDataEvent.delete(DK1, 3, 11, Side.SELL, 5_000));

        TopOfBook top = gateway.topOfBook(DK1);

        assertEquals(5_000, top.lastTradePriceTicks());
        assertFalse(top.hasAsk());
        assertEquals(Prices.NO_PRICE, top.midPriceTicks());
    }

    @Test
    void ignoresDuplicateAndOldMessages() {
        MarketDataEvent add = MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10);

        gateway.onMarketData(add);
        gateway.onMarketData(add); // delivered twice

        assertEquals(1, gateway.book(DK1).orderCount());
    }

    @Test
    void aSequenceGapMakesTheFeedStale() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));

        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.BUY, 4_970, 10)); // 2 was lost

        assertEquals(FeedState.STALE, gateway.state(DK1));
        assertFalse(gateway.isLive(DK1));
        assertEquals(1, gateway.gapsDetected());
        assertEquals(1, gateway.lastSequence(DK1));
        assertEquals(1, gateway.book(DK1).orderCount()); // nothing after the gap was applied
    }

    @Test
    void staleFeedIgnoresFurtherEventsUntilRecovered() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.BUY, 4_970, 10)); // 1 was lost

        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.BUY, 4_960, 10));

        assertTrue(gateway.book(DK1).isEmpty());
        assertEquals(FeedState.STALE, gateway.state(DK1));
    }

    @Test
    void aGapOnOneInstrumentDoesNotAffectTheOthers() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.BUY, 4_970, 10));

        gateway.onMarketData(MarketDataEvent.add(DK2, 1, 21, Side.SELL, 5_000, 1));

        assertTrue(gateway.isLive(DK2));
        assertEquals(1, gateway.book(DK2).orderCount());
    }

    @Test
    void eventsThatDoNotMatchTheLocalBookMakeTheFeedStale() {
        gateway.onMarketData(MarketDataEvent.modify(DK1, 1, 99, Side.BUY, 4_980, 5)); // unknown order

        assertEquals(FeedState.STALE, gateway.state(DK1));
    }

    @Test
    void tellsTheStateListenerOnceWhenTheFeedGoesStale() {
        List<String> changes = new ArrayList<>();
        gateway.setStateListener((instrumentId, state) -> changes.add(instrumentId + " " + state));

        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.BUY, 4_970, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 4, 14, Side.BUY, 4_970, 10));

        assertEquals(List.of("1 STALE"), changes);
    }

    @Test
    void doesNotPublishABookThatWentStaleBeforeTheFlush() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.BUY, 4_960, 10)); // gap

        gateway.flushUpdates();

        assertTrue(updatedInstruments.isEmpty());
    }

    @Test
    void asksForASnapshotWhenItLosesAMessage() {
        List<Integer> requests = new ArrayList<>();
        gateway.setSnapshotRequester(requests::add);
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));

        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.BUY, 4_960, 10)); // 2 was lost

        assertEquals(List.of(DK1), requests);
    }

    @Test
    void recoversFromASnapshotAndAppliesTheEventsBufferedAfterIt() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.BUY, 4_960, 10)); // 2 was lost
        // While the snapshot is on its way, the feed goes on:
        gateway.onMarketData(MarketDataEvent.add(DK1, 4, 14, Side.SELL, 5_010, 5));
        gateway.onMarketData(MarketDataEvent.delete(DK1, 5, 11, Side.BUY, 4_980));
        BookSnapshot snapshotAt3 = new BookSnapshot(DK1, 3, List.of(
                new SnapshotOrder(11, Side.BUY, 4_980, 10),
                new SnapshotOrder(12, Side.BUY, 4_970, 10),
                new SnapshotOrder(13, Side.BUY, 4_960, 10)));

        gateway.onSnapshot(snapshotAt3);

        assertTrue(gateway.isLive(DK1));
        assertEquals(5, gateway.lastSequence(DK1));
        assertEquals(List.of("BUY 4970 10 #12", "BUY 4960 10 #13", "SELL 5010 5 #14"), Books.contents(gateway.book(DK1)));
        assertEquals(1, gateway.recoveries());
    }

    @Test
    void staysStaleWhileEventsAfterTheSnapshotAreMissingToo() {
        List<Integer> requests = new ArrayList<>();
        gateway.setSnapshotRequester(requests::add);
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 3, 13, Side.BUY, 4_960, 10)); // 2 was lost
        gateway.onMarketData(MarketDataEvent.add(DK1, 6, 16, Side.BUY, 4_950, 10)); // 4 and 5 lost too

        gateway.onSnapshot(new BookSnapshot(DK1, 3, List.of(new SnapshotOrder(11, Side.BUY, 4_980, 10))));

        assertEquals(FeedState.STALE, gateway.state(DK1));
        assertEquals(List.of(DK1, DK1), requests); // asked again

        gateway.onSnapshot(new BookSnapshot(DK1, 6, List.of(new SnapshotOrder(16, Side.BUY, 4_950, 10))));

        assertTrue(gateway.isLive(DK1));
        assertEquals(List.of("BUY 4950 10 #16"), Books.contents(gateway.book(DK1)));
    }

    @Test
    void ignoresSnapshotsForALiveFeed() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));

        gateway.onSnapshot(new BookSnapshot(DK1, 7, List.of()));

        assertEquals(1, gateway.book(DK1).orderCount());
        assertEquals(1, gateway.lastSequence(DK1));
    }

    @Test
    void publishesTheRebuiltBookAndTheLiveStateAfterRecovery() {
        List<String> changes = new ArrayList<>();
        gateway.setStateListener((instrumentId, state) -> changes.add(instrumentId + " " + state));
        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.BUY, 4_970, 10)); // 1 was lost

        gateway.onSnapshot(new BookSnapshot(DK1, 2, List.of(new SnapshotOrder(12, Side.BUY, 4_970, 10))));
        gateway.flushUpdates();

        assertEquals(List.of("1 STALE", "1 LIVE"), changes);
        assertEquals(List.of(DK1), updatedInstruments);
    }

    @Test
    void notifiesOncePerFlushAndOnlyForChangedBooks() {
        gateway.onMarketData(MarketDataEvent.add(DK1, 1, 11, Side.BUY, 4_980, 10));
        gateway.onMarketData(MarketDataEvent.add(DK1, 2, 12, Side.BUY, 4_970, 10));
        gateway.flushUpdates();
        gateway.flushUpdates(); // nothing changed in between

        assertEquals(List.of(DK1), updatedInstruments);

        gateway.onMarketData(MarketDataEvent.add(DK2, 1, 21, Side.SELL, 5_000, 1));
        gateway.flushUpdates();

        assertEquals(List.of(DK1, DK2), updatedInstruments);
    }

    @Test
    void ignoresInstrumentsWithoutASubscription() {
        gateway.onMarketData(MarketDataEvent.add(99, 1, 11, Side.BUY, 4_980, 10));
        gateway.flushUpdates();

        assertTrue(updatedInstruments.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> gateway.book(99));
    }

    @Test
    void localBookMirrorsTheExchangeBook() {
        SimulatedExchange exchange = new SimulatedExchange();
        exchange.addInstrument(Instrument.of(DK1, "DK1-2026-10-01-14:00"));
        exchange.addMarketDataListener(gateway);

        exchange.submit(new NewOrderRequest(1, 1, DK1, Side.BUY, 4_980, 10));
        exchange.submit(new NewOrderRequest(1, 2, DK1, Side.BUY, 4_970, 5));
        exchange.submit(new NewOrderRequest(2, 1, DK1, Side.SELL, 5_010, 8));
        exchange.submit(new NewOrderRequest(2, 2, DK1, Side.SELL, 5_020, 8));
        exchange.submit(new NewOrderRequest(3, 1, DK1, Side.BUY, 5_015, 12)); // sweeps 5010, rests 4 @ 50.15
        exchange.submit(new NewOrderRequest(3, 2, DK1, Side.SELL, 4_975, 3)); // partial fill of 50.15
        exchange.submit(new CancelRequest(1, 2, DK1));
        exchange.submit(new ModifyRequest(2, 2, DK1, 5_030, 4));

        assertEquals(Books.contents(exchange.book(DK1)), Books.contents(gateway.book(DK1)));
        assertEquals(exchange.lastSequence(DK1), gateway.lastSequence(DK1));
    }
}
