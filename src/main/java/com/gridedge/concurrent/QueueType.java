package com.gridedge.concurrent;

/** The queue implementations that can connect two threads. */
public enum QueueType {
    /** {@link BlockingMessageQueue}: lock-based JDK {@code ArrayBlockingQueue}. */
    BLOCKING,
    /** {@link SpscRingBuffer}: lock-free, one producer and one consumer only. */
    SPSC_RING_BUFFER;

    public <E> MessageQueue<E> create(int capacity) {
        return switch (this) {
            case BLOCKING -> new BlockingMessageQueue<>(capacity);
            case SPSC_RING_BUFFER -> new SpscRingBuffer<>(capacity);
        };
    }
}
