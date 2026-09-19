package com.gridedge.concurrent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class SpscRingBufferTest {

    @Test
    void capacityIsRoundedUpToAPowerOfTwo() {
        assertEquals(8, new SpscRingBuffer<>(5).capacity());
        assertEquals(8, new SpscRingBuffer<>(8).capacity());
        assertEquals(1, new SpscRingBuffer<>(1).capacity());
        assertThrows(IllegalArgumentException.class, () -> new SpscRingBuffer<>(0));
    }

    @Test
    void keepsFirstInFirstOutOrder() {
        SpscRingBuffer<String> queue = new SpscRingBuffer<>(4);

        assertTrue(queue.offer("a"));
        assertTrue(queue.offer("b"));
        assertTrue(queue.offer("c"));

        assertEquals("a", queue.poll());
        assertEquals("b", queue.poll());
        assertEquals("c", queue.poll());
        assertNull(queue.poll());
    }

    @Test
    void refusesToOverwriteWhenFull() {
        SpscRingBuffer<Integer> queue = new SpscRingBuffer<>(2);

        assertTrue(queue.offer(1));
        assertTrue(queue.offer(2));
        assertFalse(queue.offer(3));

        assertEquals(1, queue.poll());
        assertTrue(queue.offer(3)); // one slot free again
        assertEquals(2, queue.poll());
        assertEquals(3, queue.poll());
    }

    @Test
    void wrapsAroundTheArrayManyTimes() {
        SpscRingBuffer<Integer> queue = new SpscRingBuffer<>(4);

        for (int i = 0; i < 1_000; i++) {
            assertTrue(queue.offer(i));
            assertTrue(queue.offer(-i));
            assertEquals(i, queue.poll());
            assertEquals(-i, queue.poll());
        }
        assertNull(queue.poll());
    }

    @Test
    void rejectsNullBecauseNullMeansEmpty() {
        assertThrows(NullPointerException.class, () -> new SpscRingBuffer<>(4).offer(null));
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void transfersTenMillionMessagesBetweenTwoThreadsInOrder() throws Exception {
        SpscRingBuffer<Long> queue = new SpscRingBuffer<>(1_024);
        long count = 10_000_000;
        AtomicReference<String> problem = new AtomicReference<>();

        Thread consumer = new Thread(() -> {
            try {
                for (long expected = 0; expected < count; expected++) {
                    long actual = queue.take();
                    if (actual != expected) {
                        problem.set("expected " + expected + " but got " + actual);
                        return;
                    }
                }
            } catch (InterruptedException e) {
                problem.set("interrupted");
            }
        });
        consumer.start();
        for (long i = 0; i < count; i++) {
            queue.put(i);
        }
        consumer.join();

        assertNull(problem.get());
        assertNull(queue.poll());
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void waitingTakeCanBeInterrupted() throws Exception {
        SpscRingBuffer<Integer> queue = new SpscRingBuffer<>(4);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread consumer = new Thread(() -> {
            try {
                queue.take();
            } catch (Throwable t) {
                thrown.set(t);
            }
        });

        consumer.start();
        consumer.interrupt();
        consumer.join();

        assertTrue(thrown.get() instanceof InterruptedException);
    }
}
