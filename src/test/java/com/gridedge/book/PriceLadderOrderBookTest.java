package com.gridedge.book;

import static com.gridedge.book.TestOrders.buy;
import static com.gridedge.book.TestOrders.sell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The shared order book contract plus the things only a price ladder has: a fixed price range. */
class PriceLadderOrderBookTest extends OrderBookContractTest {

    @Override
    protected OrderBook createBook() {
        return new PriceLadderOrderBook();
    }

    @Test
    void rejectsPricesOutsideTheLadder() {
        OrderBook small = new PriceLadderOrderBook(4_900, 5_100);

        assertThrows(IllegalArgumentException.class, () -> small.add(buy(1, 4_899, 1)));
        assertThrows(IllegalArgumentException.class, () -> small.add(sell(2, 5_101, 1)));
        assertEquals(0, small.quantityAt(Side.BUY, 1)); // a price outside the ladder simply has nothing

        small.add(buy(3, 4_900, 1));
        small.add(sell(4, 5_100, 1));
        assertEquals(4_900, small.bestBid());
        assertEquals(5_100, small.bestAsk());
    }

    @Test
    void coversTheWholeExchangePriceRange() {
        book.add(buy(1, Prices.MIN_PRICE_TICKS, 1));
        book.add(sell(2, Prices.MAX_PRICE_TICKS, 1));

        assertEquals(Prices.MIN_PRICE_TICKS, book.bestBid());
        assertEquals(Prices.MAX_PRICE_TICKS, book.bestAsk());
    }

    @Test
    void findsTheNextBestPriceAcrossALargeGap() {
        book.add(sell(1, 5_000, 1));
        book.add(sell(2, 300_000, 1)); // €3,000.00: almost 300,000 empty slots away

        book.remove(1);

        assertEquals(300_000, book.bestAsk());
        assertEquals(List.of(new BookLevel(300_000, 1, 1)), book.levels(Side.SELL, 5));
    }

    @Test
    void emptyLevelsAreReusedWhenOrdersReturn() {
        book.add(buy(1, 4_990, 5));
        book.remove(1);

        book.add(buy(2, 4_990, 7));

        assertEquals(4_990, book.bestBid());
        assertEquals(7, book.quantityAt(Side.BUY, 4_990));
        assertEquals(1, book.levelCount(Side.BUY));
    }
}
