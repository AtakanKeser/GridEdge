package com.gridedge.concurrent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gridedge.exchange.OrderRequest;
import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationResult;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class PipelinedSimulationTest {

    @Test
    void producerAndEngineThreadsGiveExactlyTheSingleThreadedResult() {
        SimulationConfig config = SimulationConfig.defaults(42, 50_000);

        SimulationResult singleThreaded = Simulation.run(config);
        SimulationResult pipelined = PipelinedSimulation.run(config, new BlockingMessageQueue<>(1_024));

        assertEquals(singleThreaded.checksum(), pipelined.checksum());
        assertEquals(singleThreaded.stats(), pipelined.stats());
        assertEquals(singleThreaded.instruments(), pipelined.instruments());
    }

    @Test
    void theLockFreeRingBufferGivesTheSameResultToo() {
        SimulationConfig config = SimulationConfig.defaults(42, 50_000);

        SimulationResult pipelined = PipelinedSimulation.run(config, new SpscRingBuffer<>(1_024));

        assertEquals(Simulation.run(config).checksum(), pipelined.checksum());
    }

    @Test
    void aTinyQueueOnlySlowsThingsDown() {
        SimulationConfig config = SimulationConfig.defaults(7, 20_000).withFeedLossRate(0.001);

        SimulationResult pipelined = PipelinedSimulation.run(config, new BlockingMessageQueue<>(2));

        assertEquals(Simulation.run(config).checksum(), pipelined.checksum());
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void aFailingEngineThreadStopsTheProducerAndReportsTheError() {
        SimulationConfig config = SimulationConfig.defaults(1, 100_000);
        MessageQueue<OrderRequest> poisoned = new MessageQueue<>() {
            private final BlockingMessageQueue<OrderRequest> delegate = new BlockingMessageQueue<>(4);
            private int taken;

            @Override
            public boolean offer(OrderRequest message) {
                return delegate.offer(message);
            }

            @Override
            public OrderRequest poll() {
                return delegate.poll();
            }

            @Override
            public void put(OrderRequest message) throws InterruptedException {
                delegate.put(message);
            }

            @Override
            public OrderRequest take() throws InterruptedException {
                if (++taken == 1_000) {
                    throw new IllegalStateException("simulated failure on the engine thread");
                }
                return delegate.take();
            }
        };

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> PipelinedSimulation.run(config, poisoned));
        assertEquals("simulated failure on the engine thread", error.getCause().getMessage());
    }
}
