package com.gridedge.concurrent;

/** A bounded queue that hands messages from one thread to another, in order. */
public interface MessageQueue<E> {

    /** Adds a message, waiting while the queue is full. */
    void put(E message) throws InterruptedException;

    /** Removes the oldest message, waiting while the queue is empty. */
    E take() throws InterruptedException;
}
