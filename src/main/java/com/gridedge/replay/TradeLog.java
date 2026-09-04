package com.gridedge.replay;

import com.gridedge.domain.Trade;
import com.gridedge.exchange.TradeListener;
import java.util.HashMap;
import java.util.Map;

/**
 * Listens to the exchange's trade feed and keeps, per instrument, the number of trades, the traded
 * volume and a running checksum of every trade in order. The checksum lets two runs be compared
 * without storing millions of trades.
 */
public final class TradeLog implements TradeListener {

    private final Map<Integer, InstrumentTrades> byInstrument = new HashMap<>();
    private long totalTrades;
    private long totalVolume;

    @Override
    public void onTrade(Trade trade) {
        InstrumentTrades trades = byInstrument.computeIfAbsent(trade.instrumentId(), id -> new InstrumentTrades());
        trades.count++;
        trades.volume += trade.quantity();
        trades.checksum.add(trade.tradeId()).add(trade.buyOrderId()).add(trade.sellOrderId())
                .add(trade.aggressorSide().ordinal()).add(trade.priceTicks()).add(trade.quantity());
        totalTrades++;
        totalVolume += trade.quantity();
    }

    public long tradeCount(int instrumentId) {
        InstrumentTrades trades = byInstrument.get(instrumentId);
        return trades == null ? 0 : trades.count;
    }

    public long volume(int instrumentId) {
        InstrumentTrades trades = byInstrument.get(instrumentId);
        return trades == null ? 0 : trades.volume;
    }

    /** Running checksum of the trades of an instrument (the empty checksum if it never traded). */
    public long checksum(int instrumentId) {
        InstrumentTrades trades = byInstrument.get(instrumentId);
        return trades == null ? new StateChecksum().value() : trades.checksum.value();
    }

    public long totalTrades() {
        return totalTrades;
    }

    public long totalVolume() {
        return totalVolume;
    }

    private static final class InstrumentTrades {
        long count;
        long volume;
        final StateChecksum checksum = new StateChecksum();
    }
}
