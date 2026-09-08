package com.gridedge.book;

class PriceLadderMatchingEngineTest extends MatchingEngineContractTest {

    @Override
    protected OrderBook createBook() {
        return new PriceLadderOrderBook();
    }
}
