package com.gridedge.domain;

/** Kind of an execution report sent by the exchange to the owner of an order. */
public enum ExecType {
    /** The order was accepted and received an exchange order id. */
    ACK,
    /** The request was refused; the report carries the reason. */
    REJECT,
    /** Part of the order traded, the rest is still open. */
    PARTIAL_FILL,
    /** The order traded completely. */
    FILL,
    /** The order was removed from the book on request. */
    CANCELED
}
