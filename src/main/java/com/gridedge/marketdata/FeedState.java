package com.gridedge.marketdata;

/** Health of the market-data feed of one instrument, as seen by the gateway. */
public enum FeedState {
    /** Every event was applied in sequence: the local book matches the exchange. */
    LIVE,
    /**
     * A message was lost (sequence gap) or did not match the local book, so the book can no longer
     * be trusted. Trading on the instrument stops until the book is rebuilt from a snapshot.
     */
    STALE
}
