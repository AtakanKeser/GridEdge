package com.gridedge.book;

/** Aggregated view of one price level: its price, total open quantity and number of orders. */
public record BookLevel(long priceTicks, long quantity, int orderCount) {
}
