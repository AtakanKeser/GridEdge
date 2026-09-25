package com.gridedge.book;

import com.gridedge.domain.Order;
import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.util.LongHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Order book backed by two sorted {@link TreeMap}s of price levels.
 *
 * <ul>
 *   <li>Bids are sorted high → low and asks low → high, so the first entry of each map is the
 *       best price of that side.</li>
 *   <li>An {@code orderId → node} hash index finds any resting order in O(1), which makes cancels
 *       and fills cheap: the node is unlinked from its level directly.</li>
 * </ul>
 * Finding or creating a level costs O(log L) where L is the number of price levels on that side.
 * The best level of each side is also kept in a field, so reading the best price or the next
 * order to match is O(1) and does not allocate a map entry.
 */
public final class TreeMapOrderBook implements OrderBook {

    private final NavigableMap<Long, PriceLevel> bids = new TreeMap<>(Comparator.reverseOrder());
    private final NavigableMap<Long, PriceLevel> asks = new TreeMap<>();
    private final LongHashMap<OrderNode> ordersById = new LongHashMap<>(); // no boxing of order ids
    private PriceLevel bestBidLevel; // first entry of bids, null when there are no bids
    private PriceLevel bestAskLevel; // first entry of asks, null when there are no asks

    @Override
    public void add(Order order) {
        if (order.remainingQuantity() <= 0) {
            throw new IllegalArgumentException("cannot rest an order without open quantity: " + order);
        }
        if (ordersById.containsKey(order.orderId())) {
            throw new IllegalArgumentException("duplicate order id " + order.orderId());
        }
        PriceLevel level = levelsOf(order.side()).computeIfAbsent(order.priceTicks(), PriceLevel::new);
        ordersById.put(order.orderId(), level.append(order));
        PriceLevel best = bestLevel(order.side());
        if (best == null || order.side().isBetter(order.priceTicks(), best.priceTicks())) {
            setBestLevel(order.side(), level);
        }
    }

    @Override
    public Order remove(long orderId) {
        OrderNode node = ordersById.remove(orderId);
        if (node == null) {
            return null;
        }
        PriceLevel level = node.level;
        Side side = node.order.side();
        level.remove(node);
        if (level.isEmpty()) {
            // Empty levels are dropped so that the first entry of a side is always a real price.
            NavigableMap<Long, PriceLevel> levels = levelsOf(side);
            levels.remove(level.priceTicks());
            if (level == bestLevel(side)) {
                Map.Entry<Long, PriceLevel> next = levels.firstEntry();
                setBestLevel(side, next == null ? null : next.getValue());
            }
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
        PriceLevel best = bestLevel(side);
        return best == null ? null : best.head().order;
    }

    @Override
    public long bestPrice(Side side) {
        PriceLevel best = bestLevel(side);
        return best == null ? Prices.NO_PRICE : best.priceTicks();
    }

    @Override
    public long nextPrice(Side side, long priceTicks) {
        // Bids are sorted high to low, so the "higher" key in map order is the next lower price.
        Long next = levelsOf(side).higherKey(priceTicks);
        return next == null ? Prices.NO_PRICE : next;
    }

    @Override
    public long quantityAt(Side side, long priceTicks) {
        PriceLevel level = levelsOf(side).get(priceTicks);
        return level == null ? 0 : level.totalQuantity();
    }

    @Override
    public int levelCount(Side side) {
        return levelsOf(side).size();
    }

    @Override
    public int orderCount() {
        return ordersById.size();
    }

    @Override
    public List<BookLevel> levels(Side side, int maxLevels) {
        List<BookLevel> result = new ArrayList<>();
        for (PriceLevel level : levelsOf(side).values()) {
            if (result.size() == maxLevels) {
                break;
            }
            result.add(new BookLevel(level.priceTicks(), level.totalQuantity(), level.orderCount()));
        }
        return result;
    }

    @Override
    public List<Order> orders(Side side) {
        List<Order> result = new ArrayList<>();
        for (PriceLevel level : levelsOf(side).values()) {
            result.addAll(level.orders());
        }
        return result;
    }

    private NavigableMap<Long, PriceLevel> levelsOf(Side side) {
        return side == Side.BUY ? bids : asks;
    }

    private PriceLevel bestLevel(Side side) {
        return side == Side.BUY ? bestBidLevel : bestAskLevel;
    }

    private void setBestLevel(Side side, PriceLevel level) {
        if (side == Side.BUY) {
            bestBidLevel = level;
        } else {
            bestAskLevel = level;
        }
    }
}
