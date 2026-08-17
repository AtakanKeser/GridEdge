package com.gridedge.risk;

import java.util.Objects;

/**
 * Emergency stop for new orders.
 *
 * <p>It can be flipped from any thread (an operator console, a monitoring thread) while engine
 * threads keep reading it, so the state lives in a {@code volatile} field: every reader sees the
 * latest value without taking a lock.
 */
public final class KillSwitch {

    private volatile String reason; // null while trading is allowed

    /** Stops all new orders until {@link #reset()} is called. */
    public void activate(String reason) {
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public void reset() {
        reason = null;
    }

    public boolean isActive() {
        return reason != null;
    }

    /** Why the switch was activated, or {@code null} if it is not active. */
    public String reason() {
        return reason;
    }
}
