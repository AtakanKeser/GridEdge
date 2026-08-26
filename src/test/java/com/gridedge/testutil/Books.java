package com.gridedge.testutil;

import com.gridedge.book.BookView;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import java.util.ArrayList;
import java.util.List;

/** Helpers to compare order books in tests. */
public final class Books {

    private Books() {
    }

    /** Every resting order as "SIDE price quantity #id" in priority order, bids first. */
    public static List<String> contents(BookView book) {
        List<String> lines = new ArrayList<>();
        for (Side side : Side.values()) {
            for (Order order : book.orders(side)) {
                lines.add(side + " " + order.priceTicks() + " " + order.remainingQuantity() + " #" + order.orderId());
            }
        }
        return lines;
    }
}
