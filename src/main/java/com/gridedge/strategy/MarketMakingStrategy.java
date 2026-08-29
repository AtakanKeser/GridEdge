package com.gridedge.strategy;

import com.gridedge.book.BookLevel;
import com.gridedge.book.BookView;
import com.gridedge.domain.ExecutionReport;
import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.exchange.ExecutionListener;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.gateway.OrderGateway;
import com.gridedge.marketdata.BookUpdateListener;
import com.gridedge.risk.PositionTracker;
import java.util.Objects;

/**
 * A simple market maker for one instrument.
 *
 * <p>On every book update it:
 * <ol>
 *   <li>computes a fair value: the mid price between the best bid and the best ask of the
 *       <em>other</em> participants (counting our own quotes would make us chase ourselves);</li>
 *   <li>skews the fair value against its inventory: when long it moves down, so the bid becomes
 *       less aggressive and the ask more aggressive, which helps to sell the position off (and the
 *       other way round when short);</li>
 *   <li>wants a BUY quote below and a SELL quote above the skewed fair value, never crossing the
 *       other participants' best prices;</li>
 *   <li>when the wanted price of a side differs from the live quote, cancels the old quote and
 *       sends a new one.</li>
 * </ol>
 * Without a two-sided market there is no fair value, so the strategy pulls its quotes. At the
 * inventory limit it only quotes the side that reduces the position.
 */
public final class MarketMakingStrategy implements BookUpdateListener, ExecutionListener {

    private final int instrumentId;
    private final StrategyConfig config;
    private final OrderGateway orders;
    private final PositionTracker positions;
    private Quote bid; // live BUY quote or null
    private Quote ask; // live SELL quote or null

    public MarketMakingStrategy(int instrumentId, StrategyConfig config, OrderGateway orders,
                                PositionTracker positions) {
        this.instrumentId = instrumentId;
        this.config = Objects.requireNonNull(config, "config");
        this.orders = Objects.requireNonNull(orders, "orders");
        this.positions = Objects.requireNonNull(positions, "positions");
    }

    public int instrumentId() {
        return instrumentId;
    }

    /** Live BUY quote, or {@code null}. */
    public Quote bidQuote() {
        return bid;
    }

    /** Live SELL quote, or {@code null}. */
    public Quote askQuote() {
        return ask;
    }

    @Override
    public void onBookUpdate(int updatedInstrumentId, BookView book) {
        if (updatedInstrumentId != instrumentId) {
            return;
        }
        long bestBid = externalBestPrice(book, Side.BUY, bid);
        long bestAsk = externalBestPrice(book, Side.SELL, ask);
        if (bestBid == Prices.NO_PRICE || bestAsk == Prices.NO_PRICE) {
            cancel(bid);
            cancel(ask);
            return;
        }
        long position = positions.position(instrumentId);
        long fairValue = Math.floorDiv(bestBid + bestAsk, 2) - config.skewTicksPerMwh() * position;
        // Stay passive: a quote never crosses the other participants' best price.
        long bidPrice = Math.min(fairValue - config.halfSpreadTicks(), bestAsk - 1);
        long askPrice = Math.max(fairValue + config.halfSpreadTicks(), bestBid + 1);

        if (position < config.maxInventory()) {
            updateQuote(Side.BUY, bidPrice);
        } else {
            cancel(bid); // long enough: stop buying
        }
        if (position > -config.maxInventory()) {
            updateQuote(Side.SELL, askPrice);
        } else {
            cancel(ask); // short enough: stop selling
        }
    }

    @Override
    public void onExecutionReport(ExecutionReport report) {
        Quote quote = quoteWithClientOrderId(report.clientOrderId());
        if (quote == null) {
            return; // not a live quote, e.g. a late report for a quote we already replaced
        }
        switch (report.type()) {
            case ACK -> quote.acknowledged(report.orderId());
            case PARTIAL_FILL -> quote.partiallyFilled(report.leavesQuantity());
            case FILL, CANCELED, REJECT -> forget(quote);
        }
    }

    /**
     * Best price of a side without our own quote. Our quote is found in the book by its exchange
     * order id; the best price belongs to someone else unless our quote is all that is there.
     */
    private static long externalBestPrice(BookView book, Side side, Quote ownQuote) {
        Order ownOrder = ownQuote == null ? null : book.find(ownQuote.orderId()); // null until acknowledged
        // Our single quote fills at most one level, so the first two levels are always enough.
        for (BookLevel level : book.levels(side, 2)) {
            boolean ownLevel = ownOrder != null && ownOrder.priceTicks() == level.priceTicks();
            long ownQuantity = ownLevel ? ownOrder.remainingQuantity() : 0;
            if (level.quantity() > ownQuantity) {
                return level.priceTicks();
            }
        }
        return Prices.NO_PRICE;
    }

    /** Makes sure the quote of a side sits at {@code targetPrice}: cancel + new order if it moved. */
    private void updateQuote(Side side, long targetPrice) {
        Quote current = side == Side.BUY ? bid : ask;
        if (current != null && current.priceTicks() == targetPrice) {
            return; // already where we want it
        }
        cancel(current);
        NewOrderRequest order = orders.newOrder(instrumentId, side, targetPrice, config.quoteQuantity());
        Quote quote = new Quote(order.clientOrderId(), side, targetPrice, order.quantity());
        // Track the quote before sending it: with a synchronous exchange the ACK arrives during send().
        setQuote(side, quote);
        if (!orders.send(order).isApproved()) {
            forget(quote);
        }
    }

    private void cancel(Quote quote) {
        if (quote != null) {
            forget(quote);
            orders.cancel(instrumentId, quote.clientOrderId());
        }
    }

    private Quote quoteWithClientOrderId(long clientOrderId) {
        if (bid != null && bid.clientOrderId() == clientOrderId) {
            return bid;
        }
        if (ask != null && ask.clientOrderId() == clientOrderId) {
            return ask;
        }
        return null;
    }

    private void forget(Quote quote) {
        if (quote == bid) {
            bid = null;
        } else if (quote == ask) {
            ask = null;
        }
    }

    private void setQuote(Side side, Quote quote) {
        if (side == Side.BUY) {
            bid = quote;
        } else {
            ask = quote;
        }
    }
}
