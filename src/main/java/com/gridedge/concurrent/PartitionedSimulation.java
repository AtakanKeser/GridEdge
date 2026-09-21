package com.gridedge.concurrent;

import com.gridedge.domain.Instrument;
import com.gridedge.engine.EngineConfig;
import com.gridedge.engine.EngineStats;
import com.gridedge.engine.TradingEngine;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.replay.StateChecksum;
import com.gridedge.simulation.InstrumentResult;
import com.gridedge.simulation.MarketEventGenerator;
import com.gridedge.simulation.Simulation;
import com.gridedge.simulation.SimulationConfig;
import com.gridedge.simulation.SimulationResult;
import com.gridedge.risk.KillSwitch;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs a simulation on several engine threads, each owning a fixed subset of the instruments.
 *
 * <pre>
 *                          ┌─ SPSC queue ─→ engine thread 0 (instruments 1, 4, 7, …)
 *   producer (this thread) ┼─ SPSC queue ─→ engine thread 1 (instruments 2, 5, 8, …)
 *                          └─ SPSC queue ─→ engine thread 2 (instruments 3, 6, 9, …)
 * </pre>
 * <ul>
 *   <li>Every instrument belongs to exactly one engine thread, which alone changes its books,
 *       risk and strategy state (single writer), so the engines need no locks at all.</li>
 *   <li>Each queue has one producer and one consumer, so it can be a lock-free SPSC ring buffer.</li>
 *   <li>The only state all engine threads share is the kill switch, a single volatile field.</li>
 * </ul>
 * Instruments do not influence each other (limits, ids and random streams are per instrument),
 * so every instrument sees exactly the same sequence of events as in a single-threaded run, and the
 * combined result - including the state checksum - is identical.
 */
public final class PartitionedSimulation {

    private static final int QUEUE_CAPACITY = 16_384;

    private PartitionedSimulation() {
    }

    public static SimulationResult run(SimulationConfig config, int threads, QueueType queueType) {
        EngineConfig engineConfig = config.engineConfig();
        List<Instrument> instruments = engineConfig.instruments().stream()
                .sorted(Comparator.comparingInt(Instrument::id)).toList();
        int partitionCount = Math.min(threads, instruments.size());

        // Instrument i (in id order) belongs to partition i % partitionCount.
        int maxId = instruments.get(instruments.size() - 1).id();
        int[] partitionOf = new int[maxId + 1];
        List<List<Instrument>> owned = new ArrayList<>();
        for (int p = 0; p < partitionCount; p++) {
            owned.add(new ArrayList<>());
        }
        for (int i = 0; i < instruments.size(); i++) {
            partitionOf[instruments.get(i).id()] = i % partitionCount;
            owned.get(i % partitionCount).add(instruments.get(i));
        }

        KillSwitch killSwitch = new KillSwitch(); // shared, but only a volatile flag
        List<TradingEngine> engines = new ArrayList<>();
        List<MessageQueue<OrderRequest>> inboxes = new ArrayList<>();
        for (int p = 0; p < partitionCount; p++) {
            engines.add(new TradingEngine(engineConfig.withInstruments(owned.get(p)), killSwitch));
            inboxes.add(queueType.create(QUEUE_CAPACITY));
        }

        AtomicBoolean producerDone = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread producer = Thread.currentThread();
        List<Thread> engineThreads = new ArrayList<>();
        for (int p = 0; p < partitionCount; p++) {
            TradingEngine engine = engines.get(p);
            MessageQueue<OrderRequest> inbox = inboxes.get(p);
            engineThreads.add(new Thread(() -> {
                try {
                    runEngine(engine, inbox, producerDone);
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                    producer.interrupt(); // it may be waiting on this engine's full queue
                }
            }, "trading-engine-" + p));
        }

        long start = System.nanoTime();
        engineThreads.forEach(Thread::start);
        MarketEventGenerator generator = new MarketEventGenerator(config.seed(), config.instruments(), config.participants());
        try {
            for (long i = 0; i < config.events(); i++) {
                OrderRequest event = generator.next();
                inboxes.get(partitionOf[event.instrumentId()]).put(event);
            }
        } catch (InterruptedException e) {
            Thread.interrupted(); // an engine failed: stop producing, the error is reported below
        } finally {
            producerDone.set(true);
        }
        engineThreads.forEach(PipelinedSimulation::joinUninterruptibly);
        long elapsedNanos = System.nanoTime() - start;

        if (failure.get() != null) {
            throw new IllegalStateException("an engine thread failed", failure.get());
        }
        return combinedResult(engines, instruments, partitionOf, elapsedNanos);
    }

    /** The loop of one engine thread: process events until the producer is done and the queue is empty. */
    private static void runEngine(TradingEngine engine, MessageQueue<OrderRequest> inbox, AtomicBoolean producerDone) {
        while (true) {
            OrderRequest event = inbox.poll();
            if (event != null) {
                engine.onMarketEvent(event);
            } else if (producerDone.get()) {
                // Everything the producer put before setting the flag is visible now: drain and stop.
                while ((event = inbox.poll()) != null) {
                    engine.onMarketEvent(event);
                }
                break;
            } else {
                Thread.onSpinWait();
            }
        }
        engine.completeRecoveries();
    }

    /** Puts the engines' results back together, instrument by instrument in id order. */
    private static SimulationResult combinedResult(List<TradingEngine> engines, List<Instrument> instruments,
                                                   int[] partitionOf, long elapsedNanos) {
        EngineStats stats = engines.get(0).stats();
        for (int p = 1; p < engines.size(); p++) {
            stats = stats.plus(engines.get(p).stats());
        }
        StateChecksum checksum = new StateChecksum();
        List<InstrumentResult> results = new ArrayList<>();
        for (Instrument instrument : instruments) {
            int id = instrument.id();
            TradingEngine engine = engines.get(partitionOf[id]);
            checksum.addInstrument(id, engine.exchangeBook(id), engine.trades(), engine.positions());
            results.add(Simulation.instrumentResult(engine, instrument));
        }
        return new SimulationResult(stats, results, checksum.value(), elapsedNanos);
    }
}
