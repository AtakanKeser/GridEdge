package com.gridedge.book;

class TreeMapOrderBookTest extends OrderBookContractTest {

    @Override
    protected OrderBook createBook() {
        return new TreeMapOrderBook();
    }
}
