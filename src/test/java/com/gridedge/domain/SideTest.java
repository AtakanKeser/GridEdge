package com.gridedge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SideTest {

    @Test
    void oppositeSwapsBuyAndSell() {
        assertEquals(Side.SELL, Side.BUY.opposite());
        assertEquals(Side.BUY, Side.SELL.opposite());
    }

    @Test
    void higherBidsAndLowerAsksAreBetter() {
        assertTrue(Side.BUY.isBetter(5_010, 5_000));
        assertFalse(Side.BUY.isBetter(5_000, 5_000));
        assertTrue(Side.SELL.isBetter(-510, -500));
        assertFalse(Side.SELL.isBetter(5_010, 5_000));
    }
}
