package com.gridedge.exchange;

/**
 * A request a trader sends to the exchange.
 *
 * <p>Like in FIX, a trader refers to its orders with its own {@code clientOrderId}; it never needs
 * to know the exchange order id to cancel or modify an order.
 */
public sealed interface OrderRequest permits NewOrderRequest, CancelRequest, ModifyRequest {

    int traderId();

    long clientOrderId();

    int instrumentId();
}
