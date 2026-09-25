package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.util.LongHashMap;
import java.util.ArrayList;
import java.util.List;

/**
 * Order book backed by two arrays with one slot per possible price: a "price ladder".
 *
 * <p>The slot of a price is simply {@code price - minPrice}, so finding a level is one array access
 * instead of a tree search, and no boxed {@code Long} keys are needed. The best bid and best ask are
 * kept as array indexes:
 * <ul>
 *   <li>an order at a better price moves the best index in O(1);</li>
 *   <li>when the best level becomes empty, the book scans towards worse prices until it finds the
 *       next non-empty level. The scan is short when the book is dense and can be long when it is
 *       sparse - exactly the trade-off the benchmarks compare against {@link TreeMapOrderBook}.</li>
 * </ul>
 * Levels are created on first use and then kept, so a busy price never allocates a level again.
 * The price range must be known up front; by default it covers the exchange price limits.
 */
public final class PriceLadderOrderBook implements OrderBook {

    private static final int NONE = -1;
    private static final long MAX_SLOTS = 10_000_000; // keeps the arrays at a sane size

    private final long minPriceTicks;
    private final PriceLevel[] bids; // slot = price - minPriceTicks
    private final PriceLevel[] asks;
    private final LongHashMap<OrderNode> ordersById = new LongHashMap<>(); // no boxing of order ids
    private int bestBid = NONE;     // slot of the highest non-empty bid level
    private int bestAsk = NONE;     // slot of the lowest non-empty ask level
    private int bidLevels;          // number of non-empty bid levels
    private int askLevels;          // number of non-empty ask levels

    /** Ladder covering every price the exchange accepts. */
    public PriceLadderOrderBook() {
        this(Prices.MIN_PRICE_TICKS, Prices.MAX_PRICE_TICKS);
    }

    public PriceLadderOrderBook(long minPriceTicks, long maxPriceTicks) {
        long slots = maxPriceTicks - minPriceTicks + 1;
        if (slots <= 0 || slots > MAX_SLOTS) {
            throw new IllegalArgumentException("price range must hold between 1 and " + MAX_SLOTS + " ticks");
        }
        this.minPriceTicks = minPriceTicks;
        this.bids = new PriceLevel[(int) slots];
        this.asks = new PriceLevel[(int) slots];
    }

    @Override
    public void add(Order order) {
        if (order.remainingQuantity() <= 0) {
            throw new IllegalArgumentException("cannot rest an order without open quantity: " + order);
        }
        int slot = slotOf(order.priceTicks());
        if (ordersById.containsKey(order.orderId())) {
            throw new IllegalArgumentException("duplicate order id " + order.orderId());
        }
        PriceLevel[] ladder = ladderOf(order.side());
        PriceLevel level = ladder[slot];
        if (level == null) {
            level = new PriceLevel(order.priceTicks());
            ladder[slot] = level;
        }
        if (level.isEmpty()) {
            levelBecameNonEmpty(order.side(), slot);
        }
        ordersById.put(order.orderId(), level.append(order));
    }

    @Override
    public Order remove(long orderId) {
        OrderNode node = ordersById.remove(orderId);
        if (node == null) {
            return null;
        }
        PriceLevel level = node.level;
        level.remove(node);
        if (level.isEmpty()) {
            levelBecameEmpty(node.order.side(), slotOf(level.priceTicks()));
        }
        return node.order;
    }

    @Override
    public void reduce(long orderId, long quantity) {
        OrderNode node = ordersById.get(orderId);
        if (node == null) {
            throw new IllegalArgumentException("unknown order id " + orderId);
        }
        node.level.reduce(node, quantity);
        if (node.order.isFilled()) {
            remove(orderId);
        }
    }

    @Override
    public Order find(long orderId) {
        OrderNode node = ordersById.get(orderId);
        return node == null ? null : node.order;
    }

    @Override
    public Order bestOrder(Side side) {
        int best = side == Side.BUY ? bestBid : bestAsk;
        return best == NONE ? null : ladderOf(side)[best].head().order;
    }

    @Override
    public long bestPrice(Side side) {
        int best = side == Side.BUY ? bestBid : bestAsk;
        return best == NONE ? Prices.NO_PRICE : minPriceTicks + best;
    }

    /** Scans the slots behind {@code priceTicks}; up to the end of the ladder if no level is there. */
    @Override
    public long nextPrice(Side side, long priceTicks) {
        PriceLevel[] ladder = ladderOf(side);
        int step = side == Side.BUY ? -1 : 1;
        for (long slot = priceTicks - minPriceTicks + step; slot >= 0 && slot < ladder.length; slot += step) {
            PriceLevel level = ladder[(int) slot];
            if (level != null && !level.isEmpty()) {
                return level.priceTicks();
            }
        }
        return Prices.NO_PRICE;
    }

    @Override
    public long quantityAt(Side side, long priceTicks) {
        long slot = priceTicks - minPriceTicks;
        if (slot < 0 || slot >= bids.length) {
            return 0;
        }
        PriceLevel level = ladderOf(side)[(int) slot];
        return level == null ? 0 : level.totalQuantity();
    }

    @Override
    public int levelCount(Side side) {
        return side == Side.BUY ? bidLevels : askLevels;
    }

    @Override
    public int orderCount() {
        return ordersById.size();
    }

    @Override
    public List<BookLevel> levels(Side side, int maxLevels) {
        List<BookLevel> result = new ArrayList<>();
        for (PriceLevel level : nonEmptyLevels(side, Math.min(maxLevels, levelCount(side)))) {
            result.add(new BookLevel(level.priceTicks(), level.totalQuantity(), level.orderCount()));
        }
        return result;
    }

    @Override
    public List<Order> orders(Side side) {
        List<Order> result = new ArrayList<>();
        for (PriceLevel level : nonEmptyLevels(side, levelCount(side))) {
            result.addAll(level.orders());
        }
        return result;
    }

    /** The first {@code count} non-empty levels of a side, walking from the best price outwards. */
    private List<PriceLevel> nonEmptyLevels(Side side, int count) {
        List<PriceLevel> result = new ArrayList<>(count);
        PriceLevel[] ladder = ladderOf(side);
        int step = side == Side.BUY ? -1 : 1; // bids get worse downwards, asks upwards
        int slot = side == Side.BUY ? bestBid : bestAsk;
        while (result.size() < count) {
            PriceLevel level = ladder[slot];
            if (level != null && !level.isEmpty()) {
                result.add(level);
            }
            slot += step;
        }
        return result;
    }

    private void levelBecameNonEmpty(Side side, int slot) {
        if (side == Side.BUY) {
            bidLevels++;
            if (bestBid == NONE || slot > bestBid) {
                bestBid = slot;
            }
        } else {
            askLevels++;
            if (bestAsk == NONE || slot < bestAsk) {
                bestAsk = slot;
            }
        }
    }

    private void levelBecameEmpty(Side side, int slot) {
        if (side == Side.BUY) {
            bidLevels--;
            if (slot == bestBid) {
                bestBid = bidLevels == 0 ? NONE : nextNonEmpty(bids, slot, -1);
            }
        } else {
            askLevels--;
            if (slot == bestAsk) {
                bestAsk = askLevels == 0 ? NONE : nextNonEmpty(asks, slot, 1);
            }
        }
    }

    /** Scans from {@code slot} in direction {@code step} to the next non-empty level (one must exist). */
    private static int nextNonEmpty(PriceLevel[] ladder, int slot, int step) {
        int next = slot + step;
        while (ladder[next] == null || ladder[next].isEmpty()) {
            next += step;
        }
        return next;
    }

    private int slotOf(long priceTicks) {
        long slot = priceTicks - minPriceTicks;
        if (slot < 0 || slot >= bids.length) {
            throw new IllegalArgumentException("price " + Prices.format(priceTicks) + " is outside the ladder range");
        }
        return (int) slot;
    }

    private PriceLevel[] ladderOf(Side side) {
        return side == Side.BUY ? bids : asks;
    }
}
