package com.gridedge.domain;

/** Why the exchange refused a request. {@link #NONE} is used by every report that is not a reject. */
public enum RejectReason {
    NONE,
    UNKNOWN_INSTRUMENT,
    INVALID_QUANTITY,
    PRICE_OUT_OF_BOUNDS,
    DUPLICATE_CLIENT_ORDER_ID,
    UNKNOWN_ORDER
}
