package com.gridedge.benchmark;

/**
 * How the resting orders of a benchmark book are spread over prices.
 *
 * <ul>
 *   <li>{@link #DENSE}: many orders on neighbouring ticks, as in a liquid market;</li>
 *   <li>{@link #SPARSE}: few orders with wide gaps between the prices, as in an illiquid contract.
 *       A price ladder has to scan those gaps whenever its best level empties.</li>
 * </ul>
 */
public enum Liquidity {
    DENSE(1),
    SPARSE(50);

    /** Distance in ticks between neighbouring price levels. */
    final int tickGap;

    Liquidity(int tickGap) {
        this.tickGap = tickGap;
    }
}
