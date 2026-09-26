package com.gridedge.engine;

import com.gridedge.book.BookView;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Instrument;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.exchange.SimulatedExchange;
import com.gridedge.gateway.OrderGateway;
import com.gridedge.marketdata.BookSnapshot;
import com.gridedge.marketdata.FeedState;
import com.gridedge.marketdata.MarketDataGateway;
import com.gridedge.replay.EventRecorder;
import com.gridedge.replay.StateChecksum;
import com.gridedge.replay.TradeLog;
import com.gridedge.risk.KillSwitch;
import com.gridedge.risk.PositionTracker;
import com.gridedge.risk.RiskEngine;
import com.gridedge.strategy.MarketMakingStrategy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The simulated exchange and our complete trading system for a set of instruments, on one thread.
 *
 * <pre>
 *   market event → exchange → market data → gateway → strategy → risk → order gateway → exchange …
 * </pre>
 *
 * <p>Requests are processed strictly one at a time through a FIFO queue. No component calls the
 * exchange directly: the order gateway only queues requests, and the engine submits them after the
 * current request is completely finished. That keeps every run deterministic and makes re-entrant
 * calls into the exchange impossible.
 *
 * <p>Market-data recovery: when our gateway loses a message it asks for a snapshot. The engine
 * takes the snapshot from the exchange right after the current request (so it matches the feed
 * exactly) and delivers it a few market events of that instrument later, like a real snapshot
 * that takes time to arrive. Meanwhile the gateway buffers the incremental events.
 *
 * <p>The engine owns all of its state and is not thread-safe: exactly one thread drives it
 * (the single-writer principle).
 */
public final class TradingEngine {

    /** Trader id of our own trading system at the exchange. */
    public static final int STRATEGY_TRADER_ID = 1;

    /** One market event causing more requests than this can only be a feedback loop in a strategy. */
    private static final int MAX_REQUESTS_PER_EVENT = 10_000;

    private final List<Instrument> instruments;
    private final SimulatedExchange exchange;
    private final MarketDataGateway marketData;
    private final PositionTracker positions = new PositionTracker();
    private final TradeLog tradeLog = new TradeLog();
    private final RiskEngine risk;
    private final OrderGateway orders;
    private final Map<Integer, MarketMakingStrategy> strategies = new HashMap<>();
    private final ArrayDeque<OrderRequest> pendingRequests = new ArrayDeque<>();
    private final List<Integer> snapshotRequests = new ArrayList<>();
    private final Map<Integer, ScheduledSnapshot> scheduledSnapshots = new TreeMap<>();
    private final int snapshotDelay;
    private EventRecorder recorder; // null unless recording
    private long marketEvents;
    private long requests;

    public TradingEngine(EngineConfig config) {
        this(config, new KillSwitch());
    }

    public TradingEngine(EngineConfig config, KillSwitch killSwitch) {
        instruments = config.instruments();
        snapshotDelay = config.snapshotDelay();
        exchange = new SimulatedExchange(config.bookFactory());
        marketData = new MarketDataGateway(config.bookFactory());
        // No new orders on an instrument whose market data cannot be trusted.
        risk = new RiskEngine(config.riskLimits(), positions, killSwitch, marketData::isLive);
        // Our orders are queued, never submitted from inside an exchange callback.
        orders = new OrderGateway(STRATEGY_TRADER_ID, risk, pendingRequests::add);

        for (Instrument instrument : instruments) {
            exchange.addInstrument(instrument);
            marketData.subscribe(instrument.id());
            strategies.put(instrument.id(),
                    new MarketMakingStrategy(instrument.id(), config.strategyConfig(), orders, positions));
        }
        exchange.connect(STRATEGY_TRADER_ID, orders);
        exchange.addMarketDataListener(config.feedFilter().apply(marketData));
        exchange.addTradeListener(tradeLog);
        orders.setListener(this::routeExecutionReport);
        marketData.setListener((instrumentId, book) -> strategies.get(instrumentId).onBookUpdate(instrumentId, book));
        marketData.setStateListener(this::onFeedStateChanged);
        marketData.setSnapshotRequester(snapshotRequests::add);
    }

    /**
     * Records from now on every request that enters the exchange and every market-data event it
     * publishes. Call it before the first market event to capture a complete, replayable run.
     */
    public void recordTo(EventRecorder eventRecorder) {
        if (recorder != null) {
            throw new IllegalStateException("already recording");
        }
        recorder = eventRecorder;
        exchange.addMarketDataListener(eventRecorder::recordMarketData);
    }

    /** Feeds one market event (a request of another participant) and processes everything it triggers. */
    public void onMarketEvent(OrderRequest event) {
        marketEvents++;
        deliverDueSnapshot(event.instrumentId());
        pendingRequests.add(event);
        processPendingRequests();
    }

    /** Delivers every snapshot still on its way, e.g. to bring all local books up to date at the end of a run. */
    public void completeRecoveries() {
        while (!scheduledSnapshots.isEmpty()) {
            for (int instrumentId : List.copyOf(scheduledSnapshots.keySet())) {
                marketData.onSnapshot(scheduledSnapshots.remove(instrumentId).snapshot);
                takeRequestedSnapshots(); // the buffered events may still have had a hole
            }
        }
    }

    private void processPendingRequests() {
        int processed = 0;
        OrderRequest request;
        while ((request = pendingRequests.poll()) != null) {
            if (++processed > MAX_REQUESTS_PER_EVENT) {
                throw new IllegalStateException("one market event caused more than " + MAX_REQUESTS_PER_EVENT
                        + " requests: the strategies are feeding back into themselves");
            }
            requests++;
            if (recorder != null) {
                recorder.recordRequest(request);
            }
            exchange.submit(request);
            takeRequestedSnapshots();
            // Strategies see each changed book once, after the whole request was applied. Whatever
            // they send is queued and processed by this same loop.
            marketData.flushUpdates();
        }
    }

    /** Takes the snapshots the gateway asked for, now that the book matches the published feed. */
    private void takeRequestedSnapshots() {
        // Runs after every request and is almost always empty: an index loop allocates nothing.
        for (int i = 0; i < snapshotRequests.size(); i++) {
            int instrumentId = snapshotRequests.get(i);
            scheduledSnapshots.put(instrumentId, new ScheduledSnapshot(exchange.snapshot(instrumentId), snapshotDelay));
        }
        snapshotRequests.clear();
    }

    /** Counts down the snapshot of an instrument and hands it to the gateway when it is due. */
    private void deliverDueSnapshot(int instrumentId) {
        ScheduledSnapshot scheduled = scheduledSnapshots.get(instrumentId);
        if (scheduled != null && --scheduled.remainingEvents == 0) {
            scheduledSnapshots.remove(instrumentId);
            marketData.onSnapshot(scheduled.snapshot);
            takeRequestedSnapshots();
            marketData.flushUpdates(); // the strategy sees the rebuilt book and can quote again
        }
    }

    /** A stale feed means we are blind: take our quotes out of the market (cancels are always allowed). */
    private void onFeedStateChanged(int instrumentId, FeedState state) {
        if (state == FeedState.STALE) {
            strategies.get(instrumentId).pullQuotes();
        }
    }

    private void routeExecutionReport(ExecutionReport report) {
        MarketMakingStrategy strategy = strategies.get(report.instrumentId());
        if (strategy != null) {
            strategy.onExecutionReport(report);
        }
    }

    public List<Instrument> instruments() {
        return instruments;
    }

    /** The exchange's order book of an instrument. */
    public BookView exchangeBook(int instrumentId) {
        return exchange.book(instrumentId);
    }

    /** Sequence of the last market-data event the exchange published for an instrument. */
    public long lastMarketDataSequence(int instrumentId) {
        return exchange.lastSequence(instrumentId);
    }

    /** State of our market-data feed for an instrument. */
    public FeedState feedState(int instrumentId) {
        return marketData.state(instrumentId);
    }

    /** Our local copy of an instrument's book, rebuilt from market data. */
    public BookView localBook(int instrumentId) {
        return marketData.book(instrumentId);
    }

    public PositionTracker positions() {
        return positions;
    }

    public MarketMakingStrategy strategy(int instrumentId) {
        return strategies.get(instrumentId);
    }

    /** Trade counts, volumes and trade checksums per instrument. */
    public TradeLog trades() {
        return tradeLog;
    }

    public EngineStats stats() {
        return new EngineStats(marketEvents, requests, tradeLog.totalTrades(), tradeLog.totalVolume(),
                orders.ordersSent(), orders.riskRejects(), marketData.gapsDetected(), marketData.recoveries());
    }

    /** Checksum of the exchange books, the trade history and our positions (see {@link StateChecksum}). */
    public long checksum() {
        return StateChecksum.compute(instruments, exchange::book, tradeLog, positions);
    }

    /** A snapshot taken from the exchange that reaches the gateway after a few more market events. */
    private static final class ScheduledSnapshot {
        final BookSnapshot snapshot;
        int remainingEvents;

        ScheduledSnapshot(BookSnapshot snapshot, int remainingEvents) {
            this.snapshot = snapshot;
            this.remainingEvents = remainingEvents;
        }
    }
}
