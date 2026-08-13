package com.gridedge.book;

import static com.gridedge.book.TestOrders.INSTRUMENT_ID;
import static com.gridedge.book.TestOrders.buy;
import static com.gridedge.book.TestOrders.sell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.IdGenerator;
import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.domain.Trade;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Matching rules that must hold for every {@link OrderBook} implementation. */
abstract class MatchingEngineContractTest {

    protected OrderBook book;
    protected RecordingMatchListener events;
    protected MatchingEngine engine;

    protected abstract OrderBook createBook();

    @BeforeEach
    void createEngine() {
        book = createBook();
        events = new RecordingMatchListener();
        engine = new MatchingEngine(INSTRUMENT_ID, book, new IdGenerator(1), events);
    }

    @Test
    void exactMatchFillsBothOrders() {
        Order sell = sell(1, 5_000, 10);
        Order buy = buy(2, 5_000, 10);

        engine.submit(sell);
        engine.submit(buy);

        assertEquals(List.of(new Trade(1, INSTRUMENT_ID, 2, 1, Side.BUY, 5_000, 10)), events.trades);
        assertTrue(sell.isFilled());
        assertTrue(buy.isFilled());
        assertTrue(book.isEmpty());
    }

    @Test
    void incomingOrderLargerThanTheBookRestsTheRemainder() {
        // BUY 10 MWh against only 4 MWh for sale: 4 MWh trade, 6 MWh wait in the book.
        engine.submit(sell(1, 5_000, 4));
        Order buy = buy(2, 5_000, 10);

        engine.submit(buy);

        assertEquals(1, events.trades.size());
        assertEquals(4, events.trades.get(0).quantity());
        assertEquals(6, buy.remainingQuantity());
        assertEquals(5_000, book.bestBid());
        assertEquals(6, book.quantityAt(Side.BUY, 5_000));
        assertEquals(Prices.NO_PRICE, book.bestAsk());
    }

    @Test
    void restingOrderLargerThanTheIncomingOrderIsPartiallyFilled() {
        Order sell = sell(1, 5_000, 10);
        engine.submit(sell);

        engine.submit(buy(2, 5_000, 3));

        assertEquals(7, sell.remainingQuantity());
        assertEquals(7, book.quantityAt(Side.SELL, 5_000));
        assertEquals(Prices.NO_PRICE, book.bestBid());
    }

    @Test
    void bestPriceTradesFirst() {
        engine.submit(sell(1, 5_010, 5));
        engine.submit(sell(2, 5_000, 5)); // better price, arrived later

        engine.submit(buy(3, 5_010, 5));

        assertEquals(2, events.trades.get(0).sellOrderId());
        assertEquals(5_000, events.trades.get(0).priceTicks());
        assertEquals(5_010, book.bestAsk());
    }

    @Test
    void oldestOrderTradesFirstAtTheSamePrice() {
        engine.submit(buy(1, 4_990, 5));
        engine.submit(buy(2, 4_990, 5));

        engine.submit(sell(3, 4_990, 7));

        assertEquals(List.of(1L, 2L), events.trades.stream().map(Trade::buyOrderId).toList());
        assertEquals(List.of(5L, 2L), events.trades.stream().map(Trade::quantity).toList());
        assertEquals(3, book.find(2).remainingQuantity());
    }

    @Test
    void sweepsSeveralPriceLevels() {
        engine.submit(sell(1, 5_000, 2));
        engine.submit(sell(2, 5_010, 3));
        engine.submit(sell(3, 5_020, 4));
        engine.submit(sell(4, 5_030, 5));

        engine.submit(buy(5, 5_020, 12));

        assertEquals(List.of(5_000L, 5_010L, 5_020L), events.trades.stream().map(Trade::priceTicks).toList());
        assertEquals(List.of(2L, 3L, 4L), events.trades.stream().map(Trade::quantity).toList());
        // 3 MWh could not trade at or below 50.20, so they now form the best bid.
        assertEquals(5_020, book.bestBid());
        assertEquals(3, book.quantityAt(Side.BUY, 5_020));
        assertEquals(5_030, book.bestAsk());
    }

    @Test
    void tradesHappenAtTheRestingOrdersPrice() {
        engine.submit(sell(1, 4_950, 5));

        engine.submit(buy(2, 5_000, 5)); // willing to pay 50.00, gets 49.50

        Trade trade = events.trades.get(0);
        assertEquals(4_950, trade.priceTicks());
        assertEquals(Side.BUY, trade.aggressorSide());
    }

    @Test
    void ordersThatDoNotCrossRestInTheBook() {
        engine.submit(buy(1, 4_990, 5));
        engine.submit(sell(2, 5_000, 5));

        assertTrue(events.trades.isEmpty());
        assertEquals(2, events.added.size());
        assertEquals(4_990, book.bestBid());
        assertEquals(5_000, book.bestAsk());
    }

    @Test
    void tradeIdsIncreaseWithEveryTrade() {
        engine.submit(sell(1, 5_000, 1));
        engine.submit(sell(2, 5_000, 1));

        engine.submit(buy(3, 5_000, 2));

        assertEquals(List.of(1L, 2L), events.trades.stream().map(Trade::tradeId).toList());
    }

    @Test
    void cancelRemovesTheOrderAndItsEmptyLevel() {
        Order buy = buy(1, 4_990, 5);
        engine.submit(buy);
        engine.submit(buy(2, 4_980, 5));

        assertSame(buy, engine.cancel(1));

        assertEquals(List.of(buy), events.canceled);
        assertFalse(book.contains(1));
        assertEquals(4_980, book.bestBid());
        assertEquals(1, book.levelCount(Side.BUY));
    }

    @Test
    void cancelledOrdersNoLongerTrade() {
        engine.submit(sell(1, 5_000, 5));
        engine.submit(sell(2, 5_000, 5));
        engine.cancel(1);

        engine.submit(buy(3, 5_000, 5));

        assertEquals(2, events.trades.get(0).sellOrderId());
        assertTrue(book.isEmpty());
    }

    @Test
    void cancelInTheMiddleOfTheQueueKeepsFifoForTheOthers() {
        engine.submit(sell(1, 5_000, 1));
        engine.submit(sell(2, 5_000, 1));
        engine.submit(sell(3, 5_000, 1));
        engine.cancel(2);

        engine.submit(buy(4, 5_000, 2));

        assertEquals(List.of(1L, 3L), events.trades.stream().map(Trade::sellOrderId).toList());
    }

    @Test
    void cancellingAnUnknownOrderReturnsNull() {
        assertNull(engine.cancel(42));
        assertTrue(events.canceled.isEmpty());
    }

    @Test
    void modifyLosesTimePriority() {
        engine.submit(sell(1, 5_000, 5));
        engine.submit(sell(2, 5_000, 5));

        // Same price, smaller size - but as cancel + new order it goes to the back of the queue.
        assertTrue(engine.modify(1, sell(3, 5_000, 4)));
        engine.submit(buy(4, 5_000, 5));

        assertEquals(2, events.trades.get(0).sellOrderId());
        assertEquals(4, book.quantityAt(Side.SELL, 5_000));
        assertEquals(3, book.bestOrder(Side.SELL).orderId());
    }

    @Test
    void modifyToACrossingPriceTradesImmediately() {
        engine.submit(buy(1, 4_990, 5));
        engine.submit(sell(2, 5_010, 5));

        engine.modify(2, sell(3, 4_990, 5));

        assertEquals(1, events.trades.size());
        assertEquals(4_990, events.trades.get(0).priceTicks());
        assertTrue(book.isEmpty());
    }

    @Test
    void modifyOfAnUnknownOrderChangesNothing() {
        engine.submit(sell(1, 5_000, 5));

        assertFalse(engine.modify(42, sell(3, 5_010, 5)));

        assertEquals(1, book.orderCount());
        assertEquals(5_000, book.bestAsk());
    }

    @Test
    void modifyCannotChangeTheSide() {
        engine.submit(sell(1, 5_000, 5));

        assertThrows(IllegalArgumentException.class, () -> engine.modify(1, buy(2, 4_000, 5)));
        assertTrue(book.contains(1));
    }

    @Test
    void rejectsDuplicateOrderIdsBeforeMatching() {
        engine.submit(sell(1, 5_000, 5));

        // Id 1 is already resting; the crossing BUY must be refused without trading.
        assertThrows(IllegalArgumentException.class, () -> engine.submit(buy(1, 5_000, 5)));

        assertTrue(events.trades.isEmpty());
        assertEquals(5, book.quantityAt(Side.SELL, 5_000));
    }

    @Test
    void rejectsZeroAndNegativeQuantities() {
        assertThrows(IllegalArgumentException.class, () -> engine.submit(buy(1, 5_000, 0)));
        assertThrows(IllegalArgumentException.class, () -> engine.submit(sell(2, 5_000, -5)));

        assertTrue(book.isEmpty());
        assertTrue(events.added.isEmpty());
    }

    @Test
    void rejectsOrdersForAnotherInstrument() {
        Order foreign = new Order(1, 7, 1, INSTRUMENT_ID + 1, Side.BUY, 5_000, 5);

        assertThrows(IllegalArgumentException.class, () -> engine.submit(foreign));
        assertTrue(book.isEmpty());
    }

    @Test
    void rejectsOrdersThatAlreadyTraded() {
        Order used = buy(1, 5_000, 5);
        used.fill(2);

        assertThrows(IllegalArgumentException.class, () -> engine.submit(used));
    }

    @Test
    void matchesNegativeElectricityPrices() {
        // Too much wind: sellers pay to get rid of power. The lowest (most negative) ask is the best.
        engine.submit(sell(1, Prices.toTicks("-5.00"), 5));
        engine.submit(sell(2, Prices.toTicks("-10.00"), 5));

        engine.submit(buy(3, Prices.toTicks("-4.00"), 8));

        assertEquals(List.of(-1_000L, -500L), events.trades.stream().map(Trade::priceTicks).toList());
        assertEquals(List.of(5L, 3L), events.trades.stream().map(Trade::quantity).toList());
        assertEquals(-500, book.bestAsk());
        assertEquals(2, book.quantityAt(Side.SELL, -500));
    }

    @Test
    void highestNegativeBidIsTheBestBid() {
        engine.submit(buy(1, Prices.toTicks("-3.00"), 5));
        engine.submit(buy(2, Prices.toTicks("-1.00"), 5));

        engine.submit(sell(3, Prices.toTicks("-2.00"), 5));

        assertEquals(2, events.trades.get(0).buyOrderId());
        assertEquals(-100, events.trades.get(0).priceTicks());
        assertEquals(-300, book.bestBid());
    }

    @Test
    void negativeBidDoesNotCrossAPositiveAsk() {
        engine.submit(sell(1, 100, 5));

        engine.submit(buy(2, -100, 5));

        assertTrue(events.trades.isEmpty());
        assertEquals(-100, book.bestBid());
        assertEquals(100, book.bestAsk());
    }

    @Test
    void ordersIntoAnEmptyBookSimplyRest() {
        engine.submit(buy(1, 4_990, 5));

        assertTrue(events.trades.isEmpty());
        assertEquals(4_990, book.bestBid());
        assertEquals(Prices.NO_PRICE, book.bestAsk());

        engine.cancel(1);
        engine.submit(sell(2, 5_010, 5));

        assertTrue(events.trades.isEmpty());
        assertEquals(Prices.NO_PRICE, book.bestBid());
        assertEquals(5_010, book.bestAsk());
    }

    @Test
    void sweepingTheWholeSideLeavesItEmpty() {
        engine.submit(sell(1, 5_000, 2));
        engine.submit(sell(2, 5_010, 2));

        engine.submit(buy(3, 6_000, 10));

        assertEquals(Prices.NO_PRICE, book.bestAsk());
        assertEquals(0, book.levelCount(Side.SELL));
        assertEquals(6_000, book.bestBid());
        assertEquals(6, book.quantityAt(Side.BUY, 6_000));
    }
}
