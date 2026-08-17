package com.gridedge.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KillSwitchTest {

    private final KillSwitch killSwitch = new KillSwitch();

    @Test
    void isInactiveByDefault() {
        assertFalse(killSwitch.isActive());
        assertNull(killSwitch.reason());
    }

    @Test
    void staysActiveUntilReset() {
        killSwitch.activate("runaway strategy");

        assertTrue(killSwitch.isActive());
        assertEquals("runaway strategy", killSwitch.reason());

        killSwitch.reset();

        assertFalse(killSwitch.isActive());
    }

    @Test
    void canBeActivatedFromAnotherThread() throws InterruptedException {
        Thread operator = new Thread(() -> killSwitch.activate("operator"));
        operator.start();
        operator.join();

        assertTrue(killSwitch.isActive());
    }
}
