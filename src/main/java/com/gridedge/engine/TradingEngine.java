package com.gridedge.engine;

import com.gridedge.book.BookView;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Instrument;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.exchange.SimulatedExchange;
import com.gridedge.gateway.OrderGateway;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    private EventRecorder recorder; // null unless recording
    private long marketEvents;
    private long requests;

    public TradingEngine(EngineConfig config) {
        this(config, new KillSwitch());
    }

    public TradingEngine(EngineConfig config, KillSwitch killSwitch) {
        instruments = config.instruments();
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
        pendingRequests.add(event);
        processPendingRequests();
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
            // Strategies see each changed book once, after the whole request was applied. Whatever
            // they send is queued and processed by this same loop.
            marketData.flushUpdates();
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
                orders.ordersSent(), orders.riskRejects(), marketData.gapsDetected());
    }

    /** Checksum of the exchange books, the trade history and our positions (see {@link StateChecksum}). */
    public long checksum() {
        return StateChecksum.compute(instruments, exchange::book, tradeLog, positions);
    }
}
