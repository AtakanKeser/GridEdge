package com.gridedge.strategy;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A simple market maker for one instrument.
 *
 * <p>On every book update it:
 * <ol>
 *   <li>computes a fair value: the mid price between the best bid and the best ask of the
 *       <em>other</em> participants (counting our own orders would make us chase ourselves);</li>
 *   <li>skews the fair value against its inventory: when long it moves down, so the bid becomes
 *       less aggressive and the ask more aggressive, which helps to sell the position off (and the
 *       other way round when short);</li>
 *   <li>wants a BUY quote below and a SELL quote above the skewed fair value, never crossing the
 *       other participants' best prices;</li>
 *   <li>when the wanted price of a side differs from the live quote, cancels the old quote and
 *       sends a new one. All cancels go out before the new quotes, so a new quote can never trade
 *       with one of our own old quotes.</li>
 * </ol>
 * Without a two-sided market there is no fair value, so the strategy pulls its quotes. At the
 * inventory limit it only quotes the side that reduces the position.
 */
public final class MarketMakingStrategy implements BookUpdateListener, ExecutionListener {

    private final int instrumentId;
    private final StrategyConfig config;
    private final OrderGateway orders;
    private final PositionTracker positions;
    /** Every quote the exchange has not finished yet: the live ones and the ones being cancelled. */
    private final List<Quote> ownOrders = new ArrayList<>();
    private Quote bid; // current BUY quote or null
    private Quote ask; // current SELL quote or null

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

    /** Current BUY quote, or {@code null}. */
    public Quote bidQuote() {
        return bid;
    }

    /** Current SELL quote, or {@code null}. */
    public Quote askQuote() {
        return ask;
    }

    @Override
    public void onBookUpdate(int updatedInstrumentId, BookView book) {
        if (updatedInstrumentId != instrumentId) {
            return;
        }
        long bestBid = externalBestPrice(book, Side.BUY);
        long bestAsk = externalBestPrice(book, Side.SELL);
        long bidTarget = Prices.NO_PRICE;
        long askTarget = Prices.NO_PRICE;
        if (bestBid != Prices.NO_PRICE && bestAsk != Prices.NO_PRICE) {
            long position = positions.position(instrumentId);
            long fairValue = Math.floorDiv(bestBid + bestAsk, 2) - config.skewTicksPerMwh() * position;
            // Stay passive: a quote never crosses the other participants' best price, and at the
            // inventory limit only the side that reduces the position is quoted.
            if (position < config.maxInventory()) {
                bidTarget = Math.min(fairValue - config.halfSpreadTicks(), bestAsk - 1);
            }
            if (position > -config.maxInventory()) {
                askTarget = Math.max(fairValue + config.halfSpreadTicks(), bestBid + 1);
            }
        }
        // Cancels first, new quotes second.
        if (bid != null && bid.priceTicks() != bidTarget) {
            cancel(bid);
        }
        if (ask != null && ask.priceTicks() != askTarget) {
            cancel(ask);
        }
        if (bid == null && bidTarget != Prices.NO_PRICE) {
            bid = place(Side.BUY, bidTarget);
        }
        if (ask == null && askTarget != Prices.NO_PRICE) {
            ask = place(Side.SELL, askTarget);
        }
    }

    /** Cancels both quotes, e.g. when the market data can no longer be trusted. */
    public void pullQuotes() {
        if (bid != null) {
            cancel(bid);
        }
        if (ask != null) {
            cancel(ask);
        }
    }

    @Override
    public void onExecutionReport(ExecutionReport report) {
        Quote quote = ownOrder(report.clientOrderId());
        if (quote == null) {
            return; // e.g. the reject of a cancel that arrived after the quote had traded
        }
        switch (report.type()) {
            case ACK -> quote.acknowledged(report.orderId());
            case PARTIAL_FILL -> quote.partiallyFilled(report.leavesQuantity());
            case FILL, CANCELED, REJECT -> finished(quote);
        }
    }

    /**
     * Best price of a side that belongs to someone else: the first level with more quantity than
     * our own orders at that price. Our orders are found in the book by their exchange order id.
     * The levels are walked with bestPrice/nextPrice, which allocates nothing.
     */
    private long externalBestPrice(BookView book, Side side) {
        int levels = book.levelCount(side);
        long price = book.bestPrice(side);
        for (int level = 0; level < levels; level++) {
            if (book.quantityAt(side, price) > ownQuantityAt(book, side, price)) {
                return price;
            }
            if (level + 1 < levels) {
                price = book.nextPrice(side, price);
            }
        }
        return Prices.NO_PRICE;
    }

    private long ownQuantityAt(BookView book, Side side, long priceTicks) {
        long quantity = 0;
        // Index loops over ownOrders: called several times per book update, so no Iterator objects.
        for (int i = 0; i < ownOrders.size(); i++) {
            Quote quote = ownOrders.get(i);
            Order order = quote.side() == side ? book.find(quote.orderId()) : null; // null until acknowledged
            if (order != null && order.priceTicks() == priceTicks) {
                quantity += order.remainingQuantity();
            }
        }
        return quantity;
    }

    private Quote place(Side side, long priceTicks) {
        NewOrderRequest order = orders.newOrder(instrumentId, side, priceTicks, config.quoteQuantity());
        Quote quote = new Quote(order.clientOrderId(), side, priceTicks, order.quantity());
        // Track the quote before sending it: with a synchronous exchange the ACK arrives during send().
        ownOrders.add(quote);
        if (!orders.send(order).isApproved()) {
            ownOrders.remove(quote);
            return null;
        }
        return ownOrders.contains(quote) ? quote : null; // it may already have traded completely
    }

    /** Asks the exchange to cancel a quote; it stays in {@code ownOrders} until the exchange confirms. */
    private void cancel(Quote quote) {
        if (quote == bid) {
            bid = null;
        } else if (quote == ask) {
            ask = null;
        }
        orders.cancel(instrumentId, quote.clientOrderId());
    }

    private void finished(Quote quote) {
        ownOrders.remove(quote);
        if (quote == bid) {
            bid = null;
        } else if (quote == ask) {
            ask = null;
        }
    }

    private Quote ownOrder(long clientOrderId) {
        for (int i = 0; i < ownOrders.size(); i++) {
            if (ownOrders.get(i).clientOrderId() == clientOrderId) {
                return ownOrders.get(i);
            }
        }
        return null;
    }
}
