package com.gridedge.exchange;

import com.gridedge.book.BookView;
import com.gridedge.book.MatchListener;
import com.gridedge.book.MatchingEngine;
import com.gridedge.book.OrderBook;
import com.gridedge.book.TreeMapOrderBook;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.RejectReason;
import com.gridedge.domain.Side;
import com.gridedge.domain.Trade;
import com.gridedge.marketdata.BookSnapshot;
import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.marketdata.MarketDataListener;
import com.gridedge.marketdata.MarketDataPublisher;
import com.gridedge.marketdata.SnapshotOrder;
import com.gridedge.util.LongHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * A simulated power exchange.
 *
 * <p>For every request it:
 * <ol>
 *   <li>validates the request and rejects it with a reason if something is wrong;</li>
 *   <li>assigns an exchange order id to new orders;</li>
 *   <li>runs the matching engine of the instrument;</li>
 *   <li>sends ACK / REJECT / PARTIAL_FILL / FILL / CANCELED reports to the owners of the orders;</li>
 *   <li>publishes the resulting book changes as sequenced market-data events.</li>
 * </ol>
 * Every instrument has its own order book, matching engine, id ranges and market-data sequence.
 *
 * <p>The exchange is single-threaded. It must not be called again from inside one of its own
 * callbacks: a listener that wants to react with a new request has to queue it and submit it once
 * the current request is finished.
 */
public final class SimulatedExchange {

    private final Supplier<OrderBook> bookFactory;
    private final Map<Integer, InstrumentState> instruments = new HashMap<>();
    private final LongHashMap<ExecutionListener> sessions = new LongHashMap<>(); // by trader id, no boxing
    private final List<MarketDataListener> marketDataListeners = new ArrayList<>();
    private final List<TradeListener> tradeListeners = new ArrayList<>();
    private boolean processing; // true while a request is being handled

    public SimulatedExchange() {
        this(TreeMapOrderBook::new);
    }

    public SimulatedExchange(Supplier<OrderBook> bookFactory) {
        this.bookFactory = Objects.requireNonNull(bookFactory, "bookFactory");
    }

    /** Lists an instrument for trading, starting with an empty order book. */
    public void addInstrument(Instrument instrument) {
        if (instruments.containsKey(instrument.id())) {
            throw new IllegalArgumentException("instrument already listed: " + instrument);
        }
        instruments.put(instrument.id(), new InstrumentState(instrument, bookFactory.get()));
    }

    /**
     * Connects a trader. Every execution report about its orders is delivered to {@code listener};
     * reports for traders that are not connected are dropped.
     */
    public void connect(int traderId, ExecutionListener listener) {
        sessions.put(traderId, Objects.requireNonNull(listener, "listener"));
    }

    /** Subscribes to the public market-data feed of every instrument. */
    public void addMarketDataListener(MarketDataListener listener) {
        marketDataListeners.add(Objects.requireNonNull(listener, "listener"));
    }

    /** Subscribes to the trade feed: every trade of every instrument, with order ids. */
    public void addTradeListener(TradeListener listener) {
        tradeListeners.add(Objects.requireNonNull(listener, "listener"));
    }

    /** Processes one request completely, including every resulting trade and report. */
    public void submit(OrderRequest request) {
        if (processing) {
            throw new IllegalStateException("submit() called from inside an exchange callback; queue the request instead");
        }
        processing = true;
        try {
            switch (request) {
                case NewOrderRequest newOrder -> handleNewOrder(newOrder);
                case CancelRequest cancel -> handleCancel(cancel);
                case ModifyRequest modify -> handleModify(modify);
            }
        } finally {
            processing = false;
        }
    }

    /** Read-only view of the order book of an instrument. */
    public BookView book(int instrumentId) {
        return state(instrumentId).engine.book();
    }

    /** Sequence number of the last market-data event published for an instrument. */
    public long lastSequence(int instrumentId) {
        return state(instrumentId).marketData.lastSequence();
    }

    /**
     * Full snapshot of an instrument's book with the feed sequence it corresponds to. It must be
     * taken between requests: in the middle of one the book is ahead of the published feed.
     */
    public BookSnapshot snapshot(int instrumentId) {
        if (processing) {
            throw new IllegalStateException("snapshots can only be taken between requests");
        }
        InstrumentState state = state(instrumentId);
        BookView book = state.engine.book();
        List<SnapshotOrder> orders = new ArrayList<>(book.orderCount());
        for (Side side : Side.values()) {
            for (Order order : book.orders(side)) {
                orders.add(new SnapshotOrder(order.orderId(), side, order.priceTicks(), order.remainingQuantity()));
            }
        }
        return new BookSnapshot(instrumentId, state.marketData.lastSequence(), orders);
    }

    private InstrumentState state(int instrumentId) {
        InstrumentState state = instruments.get(instrumentId);
        if (state == null) {
            throw new IllegalArgumentException("unknown instrument " + instrumentId);
        }
        return state;
    }

    private void handleNewOrder(NewOrderRequest request) {
        InstrumentState state = instruments.get(request.instrumentId());
        RejectReason reason = validateNewOrder(state, request);
        if (reason != RejectReason.NONE) {
            reject(request, request.side(), request.priceTicks(), reason);
            return;
        }
        Order order = new Order(state.orderIds.next(), request.traderId(), request.clientOrderId(),
                request.instrumentId(), request.side(), request.priceTicks(), request.quantity());
        state.engine.submit(order);
    }

    private static RejectReason validateNewOrder(InstrumentState state, NewOrderRequest request) {
        if (state == null) {
            return RejectReason.UNKNOWN_INSTRUMENT;
        }
        if (request.quantity() <= 0) {
            return RejectReason.INVALID_QUANTITY;
        }
        if (!Prices.isWithinExchangeLimits(request.priceTicks())) {
            return RejectReason.PRICE_OUT_OF_BOUNDS;
        }
        if (state.liveOrder(request.traderId(), request.clientOrderId()) != null) {
            return RejectReason.DUPLICATE_CLIENT_ORDER_ID;
        }
        return RejectReason.NONE;
    }

    private void handleCancel(CancelRequest request) {
        InstrumentState state = instruments.get(request.instrumentId());
        if (state == null) {
            reject(request, null, 0, RejectReason.UNKNOWN_INSTRUMENT);
            return;
        }
        Order order = state.liveOrder(request.traderId(), request.clientOrderId());
        if (order == null) {
            // Unknown, or already filled or cancelled ("too late to cancel").
            reject(request, null, 0, RejectReason.UNKNOWN_ORDER);
            return;
        }
        state.engine.cancel(order.orderId());
    }

    private void handleModify(ModifyRequest request) {
        InstrumentState state = instruments.get(request.instrumentId());
        Order original = state == null ? null : state.liveOrder(request.traderId(), request.clientOrderId());
        RejectReason reason = validateModify(state, original, request);
        if (reason != RejectReason.NONE) {
            reject(request, original == null ? null : original.side(), request.newPriceTicks(), reason);
            return;
        }
        // Cancel + new order: same owner, side and client order id, but a new exchange order id.
        // The new quantity is the new open quantity; whatever already traded stays traded.
        Order replacement = new Order(state.orderIds.next(), original.traderId(), original.clientOrderId(),
                original.instrumentId(), original.side(), request.newPriceTicks(), request.newQuantity());
        state.engine.modify(original.orderId(), replacement);
    }

    private static RejectReason validateModify(InstrumentState state, Order original, ModifyRequest request) {
        if (state == null) {
            return RejectReason.UNKNOWN_INSTRUMENT;
        }
        if (original == null) {
            return RejectReason.UNKNOWN_ORDER;
        }
        if (request.newQuantity() <= 0) {
            return RejectReason.INVALID_QUANTITY;
        }
        if (!Prices.isWithinExchangeLimits(request.newPriceTicks())) {
            return RejectReason.PRICE_OUT_OF_BOUNDS;
        }
        return RejectReason.NONE;
    }

    private void reject(OrderRequest request, Side side, long priceTicks, RejectReason reason) {
        ExecutionListener owner = sessions.get(request.traderId());
        if (owner != null) {
            owner.onExecutionReport(ExecutionReport.reject(request.traderId(), request.clientOrderId(),
                    request.instrumentId(), side, priceTicks, reason));
        }
    }

    private void publish(MarketDataEvent event) {
        // Index loop: this runs for every market-data event, so no Iterator object per call.
        for (int i = 0; i < marketDataListeners.size(); i++) {
            marketDataListeners.get(i).onMarketData(event);
        }
    }

    /**
     * Everything the exchange keeps for one instrument. It receives the engine callbacks, sends the
     * private execution reports first and then publishes the public market data. Reports are only
     * built for traders with a session: most simulated participants have none, and building a
     * report nobody reads was measured to be a large share of all allocation.
     */
    private final class InstrumentState implements MatchListener {

        final MatchingEngine engine;
        final IdGenerator orderIds;
        final MarketDataPublisher marketData;
        /** Live orders by (trader, client order id), so traders can cancel with their own ids. */
        /** Live orders per trader, by client order id: two primitive lookups, no key objects. */
        final LongHashMap<LongHashMap<Order>> liveOrders = new LongHashMap<>();

        InstrumentState(Instrument instrument, OrderBook book) {
            this.orderIds = IdGenerator.forInstrument(instrument.id());
            this.marketData = new MarketDataPublisher(instrument.id(), SimulatedExchange.this::publish);
            this.engine = new MatchingEngine(instrument.id(), book, IdGenerator.forInstrument(instrument.id()), this);
        }

        Order liveOrder(int traderId, long clientOrderId) {
            LongHashMap<Order> ofTrader = liveOrders.get(traderId);
            return ofTrader == null ? null : ofTrader.get(clientOrderId);
        }

        private void addLiveOrder(Order order) {
            LongHashMap<Order> ofTrader = liveOrders.get(order.traderId());
            if (ofTrader == null) {
                ofTrader = new LongHashMap<>();
                liveOrders.put(order.traderId(), ofTrader);
            }
            ofTrader.put(order.clientOrderId(), order);
        }

        private void removeLiveOrder(Order order) {
            LongHashMap<Order> ofTrader = liveOrders.get(order.traderId());
            if (ofTrader != null) {
                ofTrader.remove(order.clientOrderId());
            }
        }

        @Override
        public void onOrderAccepted(Order order) {
            addLiveOrder(order);
            ExecutionListener owner = sessions.get(order.traderId());
            if (owner != null) {
                owner.onExecutionReport(ExecutionReport.ack(order));
            }
        }

        @Override
        public void onTrade(Trade trade, Order aggressor, Order resting) {
            reportFill(aggressor, trade);
            reportFill(resting, trade);
            if (aggressor.isFilled()) {
                removeLiveOrder(aggressor);
            }
            if (resting.isFilled()) {
                removeLiveOrder(resting);
            }
            for (int i = 0; i < tradeListeners.size(); i++) {
                tradeListeners.get(i).onTrade(trade);
            }
            marketData.onTrade(trade, aggressor, resting);
        }

        @Override
        public void onOrderAdded(Order order) {
            marketData.onOrderAdded(order);
        }

        @Override
        public void onOrderCanceled(Order order) {
            removeLiveOrder(order);
            ExecutionListener owner = sessions.get(order.traderId());
            if (owner != null) {
                owner.onExecutionReport(ExecutionReport.canceled(order));
            }
            marketData.onOrderCanceled(order);
        }

        private void reportFill(Order order, Trade trade) {
            ExecutionListener owner = sessions.get(order.traderId());
            if (owner != null) {
                owner.onExecutionReport(ExecutionReport.fill(order, trade));
            }
        }
    }
}
