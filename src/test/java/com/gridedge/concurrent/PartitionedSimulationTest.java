package com.gridedge.concurrent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PartitionedSimulationTest {

    private static final SimulationConfig CONFIG = SimulationConfig.defaults(42, 60_000);
    private static final SimulationResult SINGLE_THREADED = Simulation.run(CONFIG);

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 16})
    void anyNumberOfEngineThreadsGivesTheSingleThreadedResult(int threads) {
        SimulationResult partitioned = PartitionedSimulation.run(CONFIG, threads, QueueType.SPSC_RING_BUFFER);

        assertEquals(SINGLE_THREADED.checksum(), partitioned.checksum());
        assertEquals(SINGLE_THREADED.stats(), partitioned.stats());
        assertEquals(SINGLE_THREADED.instruments(), partitioned.instruments());
    }

    @Test
    void moreThreadsThanInstrumentsIsFine() {
        SimulationResult partitioned = PartitionedSimulation.run(CONFIG, 64, QueueType.BLOCKING);

        assertEquals(SINGLE_THREADED.checksum(), partitioned.checksum());
    }

    @Test
    void lossyFeedsAndRecoveriesStayDeterministicAcrossThreads() {
        SimulationConfig lossy = CONFIG.withFeedLossRate(0.001);

        SimulationResult partitioned = PartitionedSimulation.run(lossy, 4, QueueType.SPSC_RING_BUFFER);

        assertEquals(Simulation.run(lossy).checksum(), partitioned.checksum());
    }
}
