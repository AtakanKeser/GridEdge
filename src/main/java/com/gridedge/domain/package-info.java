/**
 * Core domain model shared by every layer: sides, instruments, orders, trades and execution reports.
 *
 * <p>Prices are always {@code long} ticks (1 tick = €0.01) and quantities are whole MWh, so no
 * floating point arithmetic is used anywhere on the trading path.
 */
package com.gridedge.domain;
