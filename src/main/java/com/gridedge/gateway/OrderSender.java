package com.gridedge.gateway;

import com.gridedge.exchange.OrderRequest;

/** Where the gateway sends requests: the exchange itself, a queue in front of it or a network link. */
@FunctionalInterface
public interface OrderSender {

    void send(OrderRequest request);
}
