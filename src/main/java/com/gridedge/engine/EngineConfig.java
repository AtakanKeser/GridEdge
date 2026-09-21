package com.gridedge.engine;

import com.gridedge.book.OrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.marketdata.MarketDataListener;
import com.gridedge.risk.RiskLimits;
import com.gridedge.strategy.StrategyConfig;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Everything needed to build a {@link TradingEngine}.
 *
 * @param instruments    instruments the engine lists and trades
 * @param bookFactory    order book implementation for the exchange and the local books
 * @param riskLimits     pre-trade limits of our trading system
 * @param strategyConfig settings of the market maker running on every instrument
 * @param feedFilter     wraps our market-data gateway before it is connected to the exchange feed,
 *                       e.g. to simulate lost messages; {@code UnaryOperator.identity()} for none
 * @param snapshotDelay  how many market events of an instrument pass before a requested snapshot
 *                       arrives, so that recovery has to buffer the events published meanwhile
 */
public record EngineConfig(
        List<Instrument> instruments,
        Supplier<OrderBook> bookFactory,
        RiskLimits riskLimits,
        StrategyConfig strategyConfig,
        UnaryOperator<MarketDataListener> feedFilter,
        int snapshotDelay) {

    /** Snapshot delay used unless configured otherwise. */
    public static final int DEFAULT_SNAPSHOT_DELAY = 2;


    public EngineConfig {
        instruments = List.copyOf(instruments);
        Objects.requireNonNull(bookFactory, "bookFactory");
        Objects.requireNonNull(riskLimits, "riskLimits");
        Objects.requireNonNull(strategyConfig, "strategyConfig");
        Objects.requireNonNull(feedFilter, "feedFilter");
        if (snapshotDelay < 1) {
            throw new IllegalArgumentException("snapshot delay must be at least one market event");
        }
    }

    /** The same settings for a subset of the instruments, e.g. for one partition. */
    public EngineConfig withInstruments(List<Instrument> subset) {
        return new EngineConfig(subset, bookFactory, riskLimits, strategyConfig, feedFilter, snapshotDelay);
    }

    /** Engine with a perfect market-data feed. */
    public EngineConfig(List<Instrument> instruments, Supplier<OrderBook> bookFactory, RiskLimits riskLimits,
                        StrategyConfig strategyConfig) {
        this(instruments, bookFactory, riskLimits, strategyConfig, UnaryOperator.identity(), DEFAULT_SNAPSHOT_DELAY);
    }
}
