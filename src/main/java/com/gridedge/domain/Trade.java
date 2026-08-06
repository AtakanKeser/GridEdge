package com.gridedge.domain;

/**
 * One execution between an incoming (aggressor) order and a resting order in the book.
 *
 * <p>The trade price is always the price of the resting order: the order that was in the book
 * first sets the price, and the aggressor may get a better price than its own limit.
 */
public record Trade(
        long tradeId,
        int instrumentId,
        long buyOrderId,
        long sellOrderId,
        Side aggressorSide,
        long priceTicks,
        long quantity) {
}
