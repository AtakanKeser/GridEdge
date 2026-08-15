package com.gridedge.exchange;

/**
 * Changes the price and quantity of a live order. The exchange executes it as cancel + new order,
 * so the order gets a new exchange order id and loses its time priority.
 */
public record ModifyRequest(
        int traderId,
        long clientOrderId,
        int instrumentId,
        long newPriceTicks,
        long newQuantity) implements OrderRequest {
}
