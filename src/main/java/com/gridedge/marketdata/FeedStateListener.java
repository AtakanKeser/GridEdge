package com.gridedge.marketdata;

/** Told when the feed of an instrument becomes stale or live again. */
@FunctionalInterface
public interface FeedStateListener {

    void onFeedStateChanged(int instrumentId, FeedState state);
}
