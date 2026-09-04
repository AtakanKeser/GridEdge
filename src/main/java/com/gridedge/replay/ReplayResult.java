package com.gridedge.replay;

import java.util.Map;

/**
 * Outcome of a replay.
 *
 * @param requests       requests replayed into the exchange
 * @param trades         trades the replay produced
 * @param feedEvents     recorded market-data events that were compared
 * @param feedMismatches recorded market-data events the replay did not publish identically
 * @param positions      rebuilt positions of the tracked trader, by instrument id
 * @param checksum       checksum of the rebuilt state
 */
public record ReplayResult(
        long requests,
        long trades,
        long feedEvents,
        long feedMismatches,
        Map<Integer, Long> positions,
        long checksum) {

    public ReplayResult {
        positions = Map.copyOf(positions);
    }

    /** True if the replay published exactly the recorded market data. */
    public boolean feedMatches() {
        return feedMismatches == 0;
    }
}
