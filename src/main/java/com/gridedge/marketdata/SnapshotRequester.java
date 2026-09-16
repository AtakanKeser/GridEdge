package com.gridedge.marketdata;

/**
 * How the gateway asks for a full book snapshot after it lost messages. The answer arrives later
 * through {@link MarketDataGateway#onSnapshot(BookSnapshot)}.
 */
@FunctionalInterface
public interface SnapshotRequester {

    void requestSnapshot(int instrumentId);
}
