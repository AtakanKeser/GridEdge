package com.gridedge.engine;

import com.gridedge.book.OrderBook;
import com.gridedge.domain.Instrument;
import com.gridedge.risk.RiskLimits;
import com.gridedge.strategy.StrategyConfig;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Everything needed to build a {@link TradingEngine}.
 *
 * @param instruments    instruments the engine lists and trades
 * @param bookFactory    order book implementation for the exchange and the local books
 * @param riskLimits     pre-trade limits of our trading system
 * @param strategyConfig settings of the market maker running on every instrument
 */
public record EngineConfig(
        List<Instrument> instruments,
        Supplier<OrderBook> bookFactory,
        RiskLimits riskLimits,
        StrategyConfig strategyConfig) {

    public EngineConfig {
        instruments = List.copyOf(instruments);
        Objects.requireNonNull(bookFactory, "bookFactory");
        Objects.requireNonNull(riskLimits, "riskLimits");
        Objects.requireNonNull(strategyConfig, "strategyConfig");
    }
}
