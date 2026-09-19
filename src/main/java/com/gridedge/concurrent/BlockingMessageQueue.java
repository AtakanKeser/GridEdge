package com.gridedge.concurrent;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * {@link MessageQueue} on top of the JDK's {@link ArrayBlockingQueue}: a lock protects the array,
 * and a waiting thread is parked until the other side signals it. Simple and safe for any number
 * of producers and consumers, but every hand-over costs a lock and possibly a thread wake-up.
 */
public final class BlockingMessageQueue<E> implements MessageQueue<E> {

    private final BlockingQueue<E> queue;

    public BlockingMessageQueue(int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity);
    }

    @Override
    public boolean offer(E message) {
        return queue.offer(message);
    }

    @Override
    public E poll() {
        return queue.poll();
    }

    @Override
    public void put(E message) throws InterruptedException {
        queue.put(message);
    }

    @Override
    public E take() throws InterruptedException {
        return queue.take();
    }
}
