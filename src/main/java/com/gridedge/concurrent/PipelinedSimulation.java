package com.gridedge.concurrent;

import com.gridedge.engine.TradingEngine;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationResult;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs a simulation on two threads connected by a bounded queue.
 *
 * <pre>
 *   market-data-producer thread:  generator.next() → queue.put(event)
 *   trading-engine thread:        queue.take()     → engine.onMarketEvent(event)
 * </pre>
 * Only the engine thread ever touches the engine (single writer), and the queue keeps the events in
 * order, so the outcome - trades, positions, books, checksum - is exactly the same as in a
 * single-threaded run. What changes is that generating events and processing them overlap.
 */
public final class PipelinedSimulation {

    private PipelinedSimulation() {
    }

    public static SimulationResult run(SimulationConfig config, MessageQueue<OrderRequest> queue) {
        TradingEngine engine = new TradingEngine(config.engineConfig());
        MarketEventGenerator generator = new MarketEventGenerator(config.seed(), config.instruments(), config.participants());
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Thread producer = new Thread(() -> {
            try {
                for (long i = 0; i < config.events(); i++) {
                    queue.put(generator.next());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // the engine thread failed; stop producing
            }
        }, "market-data-producer");

        Thread consumer = new Thread(() -> {
            try {
                for (long i = 0; i < config.events(); i++) {
                    engine.onMarketEvent(queue.take());
                }
            } catch (Throwable t) {
                failure.set(t);
                producer.interrupt(); // it may be blocked on a full queue
            }
        }, "trading-engine");

        long start = System.nanoTime();
        producer.start();
        consumer.start();
        joinUninterruptibly(consumer);
        joinUninterruptibly(producer);
        long elapsedNanos = System.nanoTime() - start;

        if (failure.get() != null) {
            throw new IllegalStateException("the trading engine thread failed", failure.get());
        }
        // join() makes everything the engine thread did visible to this thread.
        engine.completeRecoveries();
        return Simulation.resultOf(engine, elapsedNanos);
    }

    static void joinUninterruptibly(Thread thread) {
        boolean interrupted = false;
        while (true) {
            try {
                thread.join();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
