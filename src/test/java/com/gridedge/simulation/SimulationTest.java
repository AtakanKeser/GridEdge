package com.gridedge.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.book.BookType;
import org.junit.jupiter.api.Test;

class SimulationTest {

    @Test
    void sameSeedGivesExactlyTheSameResult() {
        SimulationResult first = Simulation.run(SimulationConfig.defaults(42, 50_000));
        SimulationResult second = Simulation.run(SimulationConfig.defaults(42, 50_000));

        assertEquals(first.stats(), second.stats());
        assertEquals(first.instruments(), second.instruments());
        assertEquals(first.checksum(), second.checksum());
    }

    @Test
    void bothOrderBookImplementationsGiveTheSameResult() {
        SimulationConfig config = SimulationConfig.defaults(42, 30_000);

        SimulationResult treeMap = Simulation.run(config.withBookType(BookType.TREE_MAP));
        SimulationResult ladder = Simulation.run(config.withBookType(BookType.PRICE_LADDER));

        assertEquals(treeMap.checksum(), ladder.checksum());
        assertEquals(treeMap.stats(), ladder.stats());
    }

    @Test
    void lossyMarketDataIsRecoveredAndStillDeterministic() {
        SimulationConfig lossy = SimulationConfig.defaults(42, 30_000).withFeedLossRate(0.001);

        SimulationResult first = Simulation.run(lossy);
        SimulationResult second = Simulation.run(lossy);

        assertTrue(first.stats().feedGaps() > 0);
        assertTrue(first.stats().recoveries() > 0);
        assertEquals(first.checksum(), second.checksum());
        assertEquals(first.stats(), second.stats());
    }

    @Test
    void differentSeedsGiveDifferentResults() {
        SimulationResult first = Simulation.run(SimulationConfig.defaults(1, 20_000));
        SimulationResult second = Simulation.run(SimulationConfig.defaults(2, 20_000));

        assertNotEquals(first.instruments(), second.instruments());
        assertNotEquals(first.checksum(), second.checksum());
    }

    @Test
    void strategyTradesWithinItsLimits() {
        SimulationConfig config = SimulationConfig.defaults(7, 50_000);

        SimulationResult result = Simulation.run(config);

        assertEquals(50_000, result.stats().marketEvents());
        assertTrue(result.stats().trades() > 5_000);
        assertTrue(result.stats().strategyOrders() > 1_000);
        for (InstrumentResult instrument : result.instruments()) {
            assertTrue(Math.abs(instrument.position()) <= config.riskLimits().maxPosition(), instrument.toString());
        }
    }

    @Test
    void reportShowsTheTotalsAndEveryInstrument() {
        SimulationConfig config = SimulationConfig.defaults(42, 1_000);

        String report = SimulationReport.format(config, Simulation.run(config));

        assertTrue(report.contains("market events        1,000"), report);
        assertTrue(report.contains("DK1-2026-10-01-12:00"), report);
        assertTrue(report.contains("DE-2026-10-01-13:45-QH"), report);
    }
}
