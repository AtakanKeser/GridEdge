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
 */
public record EngineConfig(
        List<Instrument> instruments,
        Supplier<OrderBook> bookFactory,
        RiskLimits riskLimits,
        StrategyConfig strategyConfig,
        UnaryOperator<MarketDataListener> feedFilter) {

    public EngineConfig {
        instruments = List.copyOf(instruments);
        Objects.requireNonNull(bookFactory, "bookFactory");
        Objects.requireNonNull(riskLimits, "riskLimits");
        Objects.requireNonNull(strategyConfig, "strategyConfig");
        Objects.requireNonNull(feedFilter, "feedFilter");
    }

    /** Engine with a perfect market-data feed. */
    public EngineConfig(List<Instrument> instruments, Supplier<OrderBook> bookFactory, RiskLimits riskLimits,
                        StrategyConfig strategyConfig) {
        this(instruments, bookFactory, riskLimits, strategyConfig, UnaryOperator.identity());
    }
}
