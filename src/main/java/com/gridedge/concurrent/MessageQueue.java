package com.gridedge.concurrent;

/** A bounded queue that hands messages from one thread to another, in order. */
public interface MessageQueue<E> {

    /** Adds a message if there is room; returns false when the queue is full. */
    boolean offer(E message);

    /** Removes the oldest message, or returns null when the queue is empty. */
    E poll();

    /** Adds a message, waiting while the queue is full. */
    void put(E message) throws InterruptedException;

    /** Removes the oldest message, waiting while the queue is empty. */
    E take() throws InterruptedException;
}
