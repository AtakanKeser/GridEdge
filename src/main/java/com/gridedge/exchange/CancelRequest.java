package com.gridedge.exchange;

/** Cancels the live order that the trader placed with {@code clientOrderId}. */
public record CancelRequest(int traderId, long clientOrderId, int instrumentId) implements OrderRequest {
}
