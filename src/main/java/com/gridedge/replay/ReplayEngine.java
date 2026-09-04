package com.gridedge.replay;

import com.gridedge.book.OrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.exchange.SimulatedExchange;
import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.risk.PositionTracker;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Rebuilds the state of a recorded run from its requests alone.
 *
 * <p>The exchange is deterministic: the same requests in the same order always produce the same
 * trades, books and market data. The replay feeds the recorded requests into a fresh exchange,
 * rebuilds the positions of one trader from its execution reports and checks every recorded
 * market-data event against what the replay publishes.
 */
public final class ReplayEngine {

    private ReplayEngine() {
    }

    public static ReplayResult replay(List<RecordedEvent> recording, List<Instrument> instruments,
                                      Supplier<OrderBook> bookFactory, int trackedTraderId) {
        SimulatedExchange exchange = new SimulatedExchange(bookFactory);
        instruments.forEach(exchange::addInstrument);
        PositionTracker positions = new PositionTracker();
        exchange.connect(trackedTraderId, positions::onExecutionReport);
        TradeLog trades = new TradeLog();
        exchange.addTradeListener(trades);
        // Replayed market data waits here until the matching recorded event is compared with it.
        ArrayDeque<MarketDataEvent> published = new ArrayDeque<>();
        exchange.addMarketDataListener(published::add);

        long requests = 0;
        long feedEvents = 0;
        long feedMismatches = 0;
        for (RecordedEvent event : recording) {
            switch (event) {
                case RecordedEvent.Request request -> {
                    exchange.submit(request.request());
                    requests++;
                }
                case RecordedEvent.MarketData marketData -> {
                    feedEvents++;
                    if (!marketData.event().equals(published.poll())) {
                        feedMismatches++;
                    }
                }
            }
        }
        feedMismatches += published.size(); // published by the replay but never recorded

        Map<Integer, Long> rebuiltPositions = new HashMap<>();
        for (Instrument instrument : instruments) {
            rebuiltPositions.put(instrument.id(), positions.position(instrument.id()));
        }
        long checksum = StateChecksum.compute(instruments, exchange::book, trades, positions);
        return new ReplayResult(requests, trades.totalTrades(), feedEvents, feedMismatches, rebuiltPositions, checksum);
    }
}
