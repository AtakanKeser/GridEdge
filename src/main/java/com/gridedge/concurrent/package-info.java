/**
 * Running the trading engine on several threads: bounded queues between threads, a single-producer
 * single-consumer ring buffer, and partitioning of instruments over engine threads. Every piece of
 * engine state is only ever touched by one thread (the single-writer principle), so the engine
 * itself needs no locks.
 */
package com.gridedge.concurrent;
