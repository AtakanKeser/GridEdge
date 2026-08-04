/**
 * The simulated power exchange.
 *
 * <p>It accepts order requests, validates them, assigns exchange order and trade ids, runs the
 * matching engine of the instrument and reports the outcome (ACK, REJECT, FILL, PARTIAL_FILL,
 * CANCELED) back to the owner of each order.
 */
package com.gridedge.exchange;
