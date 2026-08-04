/**
 * Order book data structures and the price-time priority matching engine.
 *
 * <p>An order book keeps the resting BUY and SELL orders of one instrument. Orders at the same price
 * form a FIFO queue ({@code PriceLevel}); the matching engine always trades against the best price
 * first and, within a price, against the oldest order first.
 */
package com.gridedge.book;
