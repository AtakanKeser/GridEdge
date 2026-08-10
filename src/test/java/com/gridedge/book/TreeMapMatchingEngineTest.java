package com.gridedge.book;

class TreeMapMatchingEngineTest extends MatchingEngineContractTest {

    @Override
    protected OrderBook createBook() {
        return new TreeMapOrderBook();
    }
}
