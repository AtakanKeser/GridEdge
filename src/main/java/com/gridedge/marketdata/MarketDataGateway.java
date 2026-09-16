package com.gridedge.marketdata;

import com.gridedge.book.BookView;
import com.gridedge.book.OrderBook;
import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Consumes the market-by-order feed and keeps a local copy of every subscribed order book.
 *
 * <ul>
 *   <li>Each event carries a sequence number. Events must arrive in order ({@code last + 1});
 *       duplicates and old events are ignored.</li>
 *   <li>A missing sequence number means a lost message: the gateway can no longer trust the book,
 *       marks the instrument {@link FeedState#STALE} and stops applying its events. The risk engine
 *       blocks new orders for stale instruments (see {@link #isLive(int)}).</li>
 *   <li>Recovery: the gateway asks for a full snapshot of the book and buffers every event that
 *       arrives in the meantime. When the snapshot comes, the book is rebuilt from it, buffered
 *       events that are already part of the snapshot are dropped, the newer ones are applied, and
 *       the feed is live again.</li>
 *   <li>Book changes are conflated: a listener hears about a changed book once per
 *       {@link #flushUpdates()}, so it never sees a half-applied state (e.g. in the middle of an
 *       order sweeping several price levels).</li>
 *   <li>{@link #topOfBook(int)} returns a best bid / ask snapshot at any time.</li>
 * </ul>
 */
public final class MarketDataGateway implements MarketDataListener {

    /** The public feed is anonymous, so local orders have no owner. */
    private static final int ANONYMOUS = 0;

    private final Supplier<OrderBook> bookFactory;
    private final Map<Integer, InstrumentFeed> feeds = new HashMap<>();
    private final List<InstrumentFeed> changedFeeds = new ArrayList<>();
    private BookUpdateListener listener = (instrumentId, book) -> { };
    private FeedStateListener stateListener = (instrumentId, state) -> { };
    private SnapshotRequester snapshotRequester = instrumentId -> { };
    private long gapsDetected;
    private long recoveries;

    public MarketDataGateway(Supplier<OrderBook> bookFactory) {
        this.bookFactory = Objects.requireNonNull(bookFactory, "bookFactory");
    }

    /** Starts tracking an instrument with an empty book, expecting sequence 1 next. */
    public void subscribe(int instrumentId) {
        feeds.computeIfAbsent(instrumentId, id -> new InstrumentFeed(id, bookFactory.get()));
    }

    public void setListener(BookUpdateListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void setStateListener(FeedStateListener stateListener) {
        this.stateListener = Objects.requireNonNull(stateListener, "stateListener");
    }

    public void setSnapshotRequester(SnapshotRequester snapshotRequester) {
        this.snapshotRequester = Objects.requireNonNull(snapshotRequester, "snapshotRequester");
    }

    @Override
    public void onMarketData(MarketDataEvent event) {
        InstrumentFeed feed = feeds.get(event.instrumentId());
        if (feed == null || event.sequence() <= feed.lastSequence) {
            return; // not subscribed, or a duplicate / old message
        }
        if (feed.state == FeedState.STALE) {
            feed.buffered.add(event); // kept until the snapshot arrives
            return;
        }
        if (event.sequence() != feed.lastSequence + 1) {
            gapsDetected++; // at least one message was lost
            startRecovery(feed, event);
            return;
        }
        if (!feed.apply(event)) {
            startRecovery(feed, event); // the event does not fit the book we have
            return;
        }
        markChanged(feed);
    }

    /**
     * Rebuilds a stale book from a snapshot and applies the buffered events that came after it.
     * If those events still have a hole, the feed stays stale and another snapshot is requested.
     */
    public void onSnapshot(BookSnapshot snapshot) {
        InstrumentFeed feed = feeds.get(snapshot.instrumentId());
        if (feed == null || feed.state != FeedState.STALE) {
            return; // nothing to recover
        }
        feed.rebuild(bookFactory.get(), snapshot);
        List<MarketDataEvent> buffered = feed.takeBuffered();
        for (int i = 0; i < buffered.size(); i++) {
            MarketDataEvent event = buffered.get(i);
            if (event.sequence() <= feed.lastSequence) {
                continue; // already contained in the snapshot
            }
            if (event.sequence() != feed.lastSequence + 1 || !feed.apply(event)) {
                feed.buffered.addAll(buffered.subList(i, buffered.size()));
                snapshotRequester.requestSnapshot(feed.instrumentId);
                return;
            }
        }
        recoveries++;
        changeState(feed, FeedState.LIVE);
        markChanged(feed); // listeners see the rebuilt book at the next flush
    }

    /**
     * Tells the listener about every book that changed since the last flush, once each. Books that
     * went stale in the meantime are not published: nobody should act on them.
     */
    public void flushUpdates() {
        // Index loop: a listener may cause more changes, which are then handled in the same flush.
        for (int i = 0; i < changedFeeds.size(); i++) {
            InstrumentFeed feed = changedFeeds.get(i);
            feed.changed = false;
            if (feed.state == FeedState.LIVE) {
                listener.onBookUpdate(feed.instrumentId, feed.book);
            }
        }
        changedFeeds.clear();
    }

    /** True if the instrument's book is in sync with the exchange and safe to trade on. */
    public boolean isLive(int instrumentId) {
        InstrumentFeed feed = feeds.get(instrumentId);
        return feed != null && feed.state == FeedState.LIVE;
    }

    public FeedState state(int instrumentId) {
        return feed(instrumentId).state;
    }

    /** Number of sequence gaps (lost messages) seen on all instruments. */
    public long gapsDetected() {
        return gapsDetected;
    }

    /** Number of times a stale book was rebuilt from a snapshot and went live again. */
    public long recoveries() {
        return recoveries;
    }

    /** Read-only view of the local book of an instrument. */
    public BookView book(int instrumentId) {
        return feed(instrumentId).book;
    }

    /** Sequence of the last event applied to an instrument's book. */
    public long lastSequence(int instrumentId) {
        return feed(instrumentId).lastSequence;
    }

    /** Best bid / ask snapshot of an instrument. */
    public TopOfBook topOfBook(int instrumentId) {
        InstrumentFeed feed = feed(instrumentId);
        OrderBook book = feed.book;
        long bid = book.bestBid();
        long ask = book.bestAsk();
        return new TopOfBook(instrumentId, feed.lastSequence,
                bid, bid == Prices.NO_PRICE ? 0 : book.quantityAt(Side.BUY, bid),
                ask, ask == Prices.NO_PRICE ? 0 : book.quantityAt(Side.SELL, ask),
                feed.lastTradePriceTicks);
    }

    private void markChanged(InstrumentFeed feed) {
        if (!feed.changed) {
            feed.changed = true;
            changedFeeds.add(feed);
        }
    }

    /** The book can no longer be trusted: stop trading, keep the event and ask for a snapshot. */
    private void startRecovery(InstrumentFeed feed, MarketDataEvent event) {
        feed.buffered.add(event);
        changeState(feed, FeedState.STALE);
        snapshotRequester.requestSnapshot(feed.instrumentId);
    }

    private void changeState(InstrumentFeed feed, FeedState state) {
        if (feed.state != state) {
            feed.state = state;
            stateListener.onFeedStateChanged(feed.instrumentId, state);
        }
    }

    private InstrumentFeed feed(int instrumentId) {
        InstrumentFeed feed = feeds.get(instrumentId);
        if (feed == null) {
            throw new IllegalArgumentException("not subscribed to instrument " + instrumentId);
        }
        return feed;
    }

    /** Local state of one instrument's feed. */
    private static final class InstrumentFeed {

        final int instrumentId;
        OrderBook book;
        long lastSequence;
        long lastTradePriceTicks = Prices.NO_PRICE;
        FeedState state = FeedState.LIVE;
        boolean changed; // changed since the last flush
        List<MarketDataEvent> buffered = new ArrayList<>(); // events received while stale

        InstrumentFeed(int instrumentId, OrderBook book) {
            this.instrumentId = instrumentId;
            this.book = book;
        }

        /** Replaces the book with the snapshot's contents. */
        void rebuild(OrderBook freshBook, BookSnapshot snapshot) {
            book = freshBook;
            for (SnapshotOrder order : snapshot.orders()) {
                book.add(new Order(order.orderId(), ANONYMOUS, 0, instrumentId, order.side(),
                        order.priceTicks(), order.quantity()));
            }
            lastSequence = snapshot.sequence();
        }

        List<MarketDataEvent> takeBuffered() {
            List<MarketDataEvent> events = buffered;
            buffered = new ArrayList<>();
            return events;
        }

        /** Applies an event; returns false (changing nothing) if it does not match the book. */
        boolean apply(MarketDataEvent event) {
            switch (event.type()) {
                case ADD -> {
                    if (book.contains(event.orderId())) {
                        return false;
                    }
                    book.add(new Order(event.orderId(), ANONYMOUS, 0, instrumentId, event.side(),
                            event.priceTicks(), event.quantity()));
                }
                case MODIFY -> {
                    Order order = book.find(event.orderId());
                    if (order == null || event.quantity() >= order.remainingQuantity()) {
                        return false;
                    }
                    book.reduce(event.orderId(), order.remainingQuantity() - event.quantity());
                }
                case DELETE -> {
                    if (book.remove(event.orderId()) == null) {
                        return false;
                    }
                }
                case TRADE -> lastTradePriceTicks = event.priceTicks();
            }
            lastSequence = event.sequence();
            return true;
        }
    }
}
