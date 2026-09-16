package com.gridedge.simulation;

import com.gridedge.book.BookType;
import com.gridedge.domain.BiddingZone;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Prices;
import com.gridedge.engine.EngineConfig;
import com.gridedge.marketdata.MarketDataListener;
import com.gridedge.risk.RiskLimits;
import com.gridedge.strategy.StrategyConfig;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Settings of one simulation run.
 *
 * @param seed           seed of the market event generator; same seed, same run
 * @param events         number of market events to generate
 * @param instruments    instruments and their starting reference prices
 * @param participants   number of simulated market participants
 * @param bookType       order book implementation
 * @param riskLimits     limits of our trading system
 * @param strategyConfig settings of our market maker
 * @param feedLossRate   share of market-data messages lost on the way to our gateway (0 = none)
 */
public record SimulationConfig(
        long seed,
        long events,
        List<SimulatedInstrument> instruments,
        int participants,
        BookType bookType,
        RiskLimits riskLimits,
        StrategyConfig strategyConfig,
        double feedLossRate) {

    private static final LocalDateTime DELIVERY_DAY = LocalDateTime.of(2026, 10, 1, 0, 0);

    public SimulationConfig {
        if (events < 0) {
            throw new IllegalArgumentException("events must not be negative");
        }
        instruments = List.copyOf(instruments);
        Objects.requireNonNull(bookType, "bookType");
        Objects.requireNonNull(riskLimits, "riskLimits");
        Objects.requireNonNull(strategyConfig, "strategyConfig");
        if (feedLossRate < 0 || feedLossRate > 1) {
            throw new IllegalArgumentException("feed loss rate must be between 0 and 1");
        }
    }

    /**
     * The default market: 16 contracts for 1 October 2026. DK1 and DK2 trade around €50/MWh; the
     * German midday hours and quarter-hours start below zero, as they do on sunny days with a lot
     * of solar power.
     */
    public static SimulationConfig defaults(long seed, long events) {
        return new SimulationConfig(seed, events, defaultInstruments(), 8, BookType.TREE_MAP,
                RiskLimits.defaults(), StrategyConfig.defaults(), 0);
    }

    public SimulationConfig withEvents(long newEvents) {
        return new SimulationConfig(seed, newEvents, instruments, participants, bookType, riskLimits, strategyConfig,
                feedLossRate);
    }

    public SimulationConfig withBookType(BookType newBookType) {
        return new SimulationConfig(seed, events, instruments, participants, newBookType, riskLimits, strategyConfig,
                feedLossRate);
    }

    public SimulationConfig withFeedLossRate(double newFeedLossRate) {
        return new SimulationConfig(seed, events, instruments, participants, bookType, riskLimits, strategyConfig,
                newFeedLossRate);
    }

    /** The engine settings derived from this simulation, with a lossy feed if a loss rate is set. */
    public EngineConfig engineConfig() {
        List<Instrument> listed = instruments.stream().map(SimulatedInstrument::instrument).toList();
        UnaryOperator<MarketDataListener> feedFilter = feedLossRate == 0
                ? UnaryOperator.identity()
                : gateway -> new LossyFeed(gateway, feedLossRate, seed);
        return new EngineConfig(listed, bookType::create, riskLimits, strategyConfig, feedFilter,
                EngineConfig.DEFAULT_SNAPSHOT_DELAY);
    }

    private static List<SimulatedInstrument> defaultInstruments() {
        List<SimulatedInstrument> result = new ArrayList<>();
        String[][] hourly = {
            {"DK1", "48.50", "52.10", "55.00", "51.25"},
            {"DK2", "53.40", "56.00", "58.75", "54.20"},
            {"DE", "3.50", "-5.00", "-12.00", "1.80"},
        };
        int id = 1;
        for (String[] zone : hourly) {
            for (int hour = 12; hour <= 15; hour++) {
                Instrument instrument = Instrument.hourly(id++, BiddingZone.valueOf(zone[0]), DELIVERY_DAY.withHour(hour));
                result.add(new SimulatedInstrument(instrument, Prices.toTicks(zone[hour - 11])));
            }
        }
        String[] quarterHourPrices = {"-2.00", "-4.50", "-6.00", "-3.25"};
        for (int quarter = 0; quarter < 4; quarter++) {
            LocalDateTime start = DELIVERY_DAY.withHour(13).withMinute(quarter * 15);
            Instrument instrument = Instrument.quarterHourly(id++, BiddingZone.DE, start);
            result.add(new SimulatedInstrument(instrument, Prices.toTicks(quarterHourPrices[quarter])));
        }
        return result;
    }
}
