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

    @Override
    public void onMarketData(MarketDataEvent event) {
        InstrumentFeed feed = feeds.get(event.instrumentId());
        if (feed == null || event.sequence() <= feed.lastSequence) {
            return; // not subscribed, or a duplicate / old message
        }
        long expected = feed.lastSequence + 1;
        if (event.sequence() != expected) {
            throw new IllegalStateException("sequence gap on instrument " + event.instrumentId()
                    + ": expected " + expected + " but got " + event.sequence());
        }
        feed.apply(event);
        if (!feed.changed) {
            feed.changed = true;
            changedFeeds.add(feed);
        }
    }

    /** Tells the listener about every book that changed since the last flush, once each. */
    public void flushUpdates() {
        // Index loop: a listener may cause more changes, which are then handled in the same flush.
        for (int i = 0; i < changedFeeds.size(); i++) {
            InstrumentFeed feed = changedFeeds.get(i);
            feed.changed = false;
            listener.onBookUpdate(feed.instrumentId, feed.book);
        }
        changedFeeds.clear();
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
        final OrderBook book;
        long lastSequence;
        long lastTradePriceTicks = Prices.NO_PRICE;
        boolean changed; // changed since the last flush

        InstrumentFeed(int instrumentId, OrderBook book) {
            this.instrumentId = instrumentId;
            this.book = book;
        }

        void apply(MarketDataEvent event) {
            switch (event.type()) {
                case ADD -> {
                    requireState(!book.contains(event.orderId()), event);
                    book.add(new Order(event.orderId(), ANONYMOUS, 0, instrumentId, event.side(),
                            event.priceTicks(), event.quantity()));
                }
                case MODIFY -> {
                    Order order = book.find(event.orderId());
                    requireState(order != null && event.quantity() < order.remainingQuantity(), event);
                    book.reduce(event.orderId(), order.remainingQuantity() - event.quantity());
                }
                case DELETE -> requireState(book.remove(event.orderId()) != null, event);
                case TRADE -> lastTradePriceTicks = event.priceTicks();
            }
            lastSequence = event.sequence();
        }

        private static void requireState(boolean consistent, MarketDataEvent event) {
            if (!consistent) {
                throw new IllegalStateException("event does not match the local book: " + event);
            }
        }
    }
}
