package com.gridedge.exchange;

import static com.gridedge.domain.ExecType.ACK;
import static com.gridedge.domain.ExecType.CANCELED;
import static com.gridedge.domain.ExecType.FILL;
import static com.gridedge.domain.ExecType.PARTIAL_FILL;
import static com.gridedge.domain.ExecType.REJECT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.ExecType;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Prices;
import com.gridedge.domain.RejectReason;
import com.gridedge.domain.Side;
import com.gridedge.domain.Trade;
import com.gridedge.marketdata.BookSnapshot;
import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.marketdata.MarketDataType;
import com.gridedge.marketdata.SnapshotOrder;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SimulatedExchangeTest {

    private static final int DK1 = 1;
    private static final int DK2 = 2;
    private static final int ALICE = 10;
    private static final int BOB = 20;

    private final SimulatedExchange exchange = new SimulatedExchange();
    private final List<ExecutionReport> aliceReports = new ArrayList<>();
    private final List<ExecutionReport> bobReports = new ArrayList<>();

    @BeforeEach
    void listInstrumentsAndConnectTraders() {
        exchange.addInstrument(Instrument.of(DK1, "DK1-2026-10-01-14:00"));
        exchange.addInstrument(Instrument.of(DK2, "DK2-2026-10-01-14:00"));
        exchange.connect(ALICE, aliceReports::add);
        exchange.connect(BOB, bobReports::add);
    }

    @Test
    void acknowledgesAValidOrderAndRestsIt() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);

        ExecutionReport ack = aliceReports.get(0);
        assertEquals(List.of(ACK), types(aliceReports));
        assertEquals(1, ack.clientOrderId());
        assertEquals(1_000_000_001L, ack.orderId());
        assertEquals(10, ack.leavesQuantity());
        assertEquals(4_980, exchange.book(DK1).bestBid());
    }

    @Test
    void assignsOrderIdsFromTheRangeOfEachInstrument() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);
        newOrder(ALICE, 2, DK2, Side.BUY, "49.80", 10);
        newOrder(ALICE, 3, DK1, Side.BUY, "49.70", 10);

        assertEquals(List.of(1_000_000_001L, 2_000_000_001L, 1_000_000_002L),
                aliceReports.stream().map(ExecutionReport::orderId).toList());
    }

    @Test
    void crossingOrdersProduceFillsForBothOwners() {
        newOrder(BOB, 7, DK1, Side.SELL, "50.00", 5);
        newOrder(ALICE, 1, DK1, Side.BUY, "50.00", 5);

        assertEquals(List.of(ACK, FILL), types(aliceReports));
        assertEquals(List.of(ACK, FILL), types(bobReports));
        ExecutionReport aliceFill = aliceReports.get(1);
        assertEquals(5, aliceFill.lastQuantity());
        assertEquals(5_000, aliceFill.lastPriceTicks());
        assertEquals(0, aliceFill.leavesQuantity());
        assertEquals(aliceFill.tradeId(), bobReports.get(1).tradeId());
        assertTrue(exchange.book(DK1).isEmpty());
    }

    @Test
    void reportsAPartialFillAndThenTheFinalFill() {
        newOrder(BOB, 7, DK1, Side.SELL, "50.00", 4);
        newOrder(ALICE, 1, DK1, Side.BUY, "50.00", 10); // 4 MWh trade, 6 MWh rest

        assertEquals(List.of(ACK, PARTIAL_FILL), types(aliceReports));
        assertEquals(6, aliceReports.get(1).leavesQuantity());

        newOrder(BOB, 8, DK1, Side.SELL, "49.90", 6); // hits the resting 6 MWh at 50.00

        assertEquals(List.of(ACK, PARTIAL_FILL, FILL), types(aliceReports));
        assertEquals(5_000, last(aliceReports).lastPriceTicks());
    }

    @Test
    void rejectsOrdersForUnknownInstruments() {
        newOrder(ALICE, 1, 99, Side.BUY, "49.80", 10);

        assertRejected(RejectReason.UNKNOWN_INSTRUMENT);
    }

    @Test
    void rejectsNonPositiveQuantities() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 0);

        assertRejected(RejectReason.INVALID_QUANTITY);
        assertTrue(exchange.book(DK1).isEmpty());
    }

    @Test
    void rejectsPricesOutsideTheExchangeLimits() {
        newOrder(ALICE, 1, DK1, Side.SELL, "-500.01", 10);

        assertRejected(RejectReason.PRICE_OUT_OF_BOUNDS);
    }

    @Test
    void acceptsAndMatchesNegativePrices() {
        // A windy night in DK1: sellers pay €12.50/MWh to get rid of their power.
        newOrder(BOB, 7, DK1, Side.SELL, "-12.50", 20);
        newOrder(ALICE, 1, DK1, Side.BUY, "-10.00", 5);

        assertEquals(List.of(ACK, FILL), types(aliceReports));
        assertEquals(Prices.toTicks("-12.50"), last(aliceReports).lastPriceTicks());
        assertEquals(15, exchange.book(DK1).quantityAt(Side.SELL, Prices.toTicks("-12.50")));
    }

    @Test
    void tradesQuarterHourContractsIndependently() {
        int quarterHour = 3;
        exchange.addInstrument(Instrument.of(quarterHour, "DK1-2026-10-01-14:15-QH"));

        newOrder(ALICE, 1, quarterHour, Side.BUY, "51.00", 2);
        newOrder(BOB, 7, DK1, Side.SELL, "50.00", 2); // the hourly contract does not trade with it

        assertEquals(List.of(ACK), types(aliceReports));
        assertEquals(5_100, exchange.book(quarterHour).bestBid());
        assertEquals(5_000, exchange.book(DK1).bestAsk());
    }

    @Test
    void rejectsADuplicateClientOrderIdWhileTheFirstOrderIsLive() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);
        newOrder(ALICE, 1, DK1, Side.BUY, "49.70", 10);

        assertRejected(RejectReason.DUPLICATE_CLIENT_ORDER_ID);
        assertEquals(1, exchange.book(DK1).orderCount());
    }

    @Test
    void cancelsByClientOrderId() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);

        exchange.submit(new CancelRequest(ALICE, 1, DK1));

        assertEquals(List.of(ACK, CANCELED), types(aliceReports));
        assertTrue(exchange.book(DK1).isEmpty());
    }

    @Test
    void cannotCancelAnOrderThatAlreadyTraded() {
        newOrder(ALICE, 1, DK1, Side.BUY, "50.00", 5);
        newOrder(BOB, 7, DK1, Side.SELL, "50.00", 5);

        exchange.submit(new CancelRequest(ALICE, 1, DK1));

        assertRejected(RejectReason.UNKNOWN_ORDER);
    }

    @Test
    void cannotCancelSomeoneElsesOrder() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);

        exchange.submit(new CancelRequest(BOB, 1, DK1)); // Bob uses Alice's client order id

        assertEquals(REJECT, last(bobReports).type());
        assertEquals(1, exchange.book(DK1).orderCount());
    }

    @Test
    void modifyIsExecutedAsCancelPlusNewOrder() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);

        exchange.submit(new ModifyRequest(ALICE, 1, DK1, Prices.toTicks("49.90"), 8));

        assertEquals(List.of(ACK, CANCELED, ACK), types(aliceReports));
        ExecutionReport replacement = last(aliceReports);
        assertEquals(1, replacement.clientOrderId());
        assertNotEquals(aliceReports.get(0).orderId(), replacement.orderId());
        assertEquals(4_990, exchange.book(DK1).bestBid());
        assertEquals(8, exchange.book(DK1).quantityAt(Side.BUY, 4_990));
    }

    @Test
    void modifiedOrderTradesWhenItsNewPriceCrosses() {
        newOrder(BOB, 7, DK1, Side.SELL, "50.00", 5);
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 5);

        exchange.submit(new ModifyRequest(ALICE, 1, DK1, Prices.toTicks("50.00"), 5));

        assertEquals(List.of(ACK, CANCELED, ACK, FILL), types(aliceReports));
        assertEquals(List.of(ACK, FILL), types(bobReports));
    }

    @Test
    void rejectsModifyOfUnknownOrders() {
        exchange.submit(new ModifyRequest(ALICE, 5, DK1, Prices.toTicks("49.90"), 8));

        assertRejected(RejectReason.UNKNOWN_ORDER);
    }

    @Test
    void clientOrderIdCanBeReusedOnceTheOrderIsDone() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);
        exchange.submit(new CancelRequest(ALICE, 1, DK1));

        newOrder(ALICE, 1, DK1, Side.BUY, "49.70", 10);

        assertEquals(List.of(ACK, CANCELED, ACK), types(aliceReports));
    }

    @Test
    void ordersOfTradersWithoutASessionStillTrade() {
        newOrder(99, 1, DK1, Side.SELL, "50.00", 5); // nobody listens for trader 99

        newOrder(ALICE, 1, DK1, Side.BUY, "50.00", 5);

        assertEquals(List.of(ACK, FILL), types(aliceReports));
    }

    @Test
    void publishesMarketDataWithASequencePerInstrument() {
        List<MarketDataEvent> feed = new ArrayList<>();
        exchange.addMarketDataListener(feed::add);

        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);
        newOrder(ALICE, 2, DK2, Side.BUY, "49.80", 10);
        newOrder(BOB, 7, DK1, Side.SELL, "49.80", 4);
        newOrder(BOB, 8, DK1, Side.SELL, "0", 0); // rejected: publishes nothing

        assertEquals(List.of(MarketDataType.ADD, MarketDataType.ADD, MarketDataType.TRADE, MarketDataType.MODIFY),
                feed.stream().map(MarketDataEvent::type).toList());
        assertEquals(List.of(1L, 1L, 2L, 3L), feed.stream().map(MarketDataEvent::sequence).toList());
        assertEquals(3, exchange.lastSequence(DK1));
        assertEquals(1, exchange.lastSequence(DK2));
    }

    @Test
    void cancelsAndModifiesArePublished() {
        List<MarketDataEvent> feed = new ArrayList<>();
        exchange.addMarketDataListener(feed::add);
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);

        exchange.submit(new ModifyRequest(ALICE, 1, DK1, Prices.toTicks("49.90"), 10));
        exchange.submit(new CancelRequest(ALICE, 1, DK1));

        assertEquals(List.of(MarketDataType.ADD, MarketDataType.DELETE, MarketDataType.ADD, MarketDataType.DELETE),
                feed.stream().map(MarketDataEvent::type).toList());
    }

    @Test
    void tradeFeedReportsEveryTradeWithBothOrderIds() {
        List<Trade> trades = new ArrayList<>();
        exchange.addTradeListener(trades::add);
        newOrder(BOB, 7, DK1, Side.SELL, "50.00", 3);
        newOrder(BOB, 8, DK1, Side.SELL, "50.10", 3);

        newOrder(ALICE, 1, DK1, Side.BUY, "50.10", 5);

        assertEquals(2, trades.size());
        Trade first = trades.get(0);
        assertEquals(bobReports.get(0).orderId(), first.sellOrderId());
        assertEquals(aliceReports.get(0).orderId(), first.buyOrderId());
        assertEquals(List.of(5_000L, 5_010L), trades.stream().map(Trade::priceTicks).toList());
    }

    @Test
    void snapshotHoldsEveryRestingOrderAndTheFeedSequence() {
        newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10);
        newOrder(ALICE, 2, DK1, Side.BUY, "49.90", 3);
        newOrder(BOB, 7, DK1, Side.SELL, "50.10", 8);
        newOrder(BOB, 8, DK1, Side.SELL, "49.90", 1); // partially fills the 49.90 bid

        BookSnapshot snapshot = exchange.snapshot(DK1);

        assertEquals(DK1, snapshot.instrumentId());
        assertEquals(exchange.lastSequence(DK1), snapshot.sequence());
        assertEquals(List.of(
                new SnapshotOrder(aliceReports.get(1).orderId(), Side.BUY, 4_990, 2),
                new SnapshotOrder(aliceReports.get(0).orderId(), Side.BUY, 4_980, 10),
                new SnapshotOrder(bobReports.get(0).orderId(), Side.SELL, 5_010, 8)), snapshot.orders());
    }

    @Test
    void snapshotsCannotBeTakenInTheMiddleOfARequest() {
        exchange.connect(ALICE, report -> exchange.snapshot(DK1));

        assertThrows(IllegalStateException.class, () -> newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10));
    }

    @Test
    void refusesReentrantCallsFromListeners() {
        exchange.connect(ALICE, report -> exchange.submit(new CancelRequest(ALICE, 1, DK1)));

        assertThrows(IllegalStateException.class, () -> newOrder(ALICE, 1, DK1, Side.BUY, "49.80", 10));
    }

    private void newOrder(int traderId, long clientOrderId, int instrumentId, Side side, String price, long quantity) {
        exchange.submit(new NewOrderRequest(traderId, clientOrderId, instrumentId, side, Prices.toTicks(price), quantity));
    }

    private void assertRejected(RejectReason reason) {
        ExecutionReport report = last(aliceReports);
        assertEquals(REJECT, report.type());
        assertEquals(reason, report.rejectReason());
    }

    private static List<ExecType> types(List<ExecutionReport> reports) {
        return reports.stream().map(ExecutionReport::type).toList();
    }

    private static ExecutionReport last(List<ExecutionReport> reports) {
        return reports.get(reports.size() - 1);
    }
}
