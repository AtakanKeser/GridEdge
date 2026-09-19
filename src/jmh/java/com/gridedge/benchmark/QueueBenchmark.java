package com.gridedge.benchmark;

import com.gridedge.concurrent.MessageQueue;
import com.gridedge.concurrent.QueueType;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Group;
import org.openjdk.jmh.annotations.GroupThreads;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Control;

/**
 * Hand-over throughput between two threads: one producer offers messages as fast as it can while
 * one consumer polls them. The consumer's score is the number of messages transferred per
 * microsecond. Waiting uses the same non-blocking offer/poll and spin for both queues, so the
 * difference is the queue itself: a lock and a shared array versus lock-free counters.
 */
@State(Scope.Group)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class QueueBenchmark {

    private static final Long MESSAGE = 42L;

    @Param({"BLOCKING", "SPSC_RING_BUFFER"})
    public QueueType queueType;

    private MessageQueue<Long> queue;

    @Setup(Level.Iteration)
    public void createQueue() {
        queue = queueType.create(1_024);
    }

    @Benchmark
    @Group("transfer")
    @GroupThreads(1)
    public void produce(Control control) {
        while (!queue.offer(MESSAGE) && !control.stopMeasurement) {
            Thread.onSpinWait();
        }
    }

    @Benchmark
    @Group("transfer")
    @GroupThreads(1)
    public Long consume(Control control) {
        Long message;
        while ((message = queue.poll()) == null && !control.stopMeasurement) {
            Thread.onSpinWait();
        }
        return message;
    }
}
