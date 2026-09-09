package com.gridedge.book;

/** The available order book implementations. */
public enum BookType {
    /** Sorted {@code TreeMap}s of price levels: O(log L) per level lookup, compact for sparse books. */
    TREE_MAP,
    /** Arrays indexed by price: O(1) level lookup, fixed memory for the whole price range. */
    PRICE_LADDER;

    public OrderBook create() {
        return switch (this) {
            case TREE_MAP -> new TreeMapOrderBook();
            case PRICE_LADDER -> new PriceLadderOrderBook();
        };
    }
}
