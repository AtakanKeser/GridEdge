/**
 * Event recording and deterministic replay. Replaying a recorded event stream must rebuild exactly
 * the same trades, positions and order books, which is verified with a state checksum.
 */
package com.gridedge.replay;
