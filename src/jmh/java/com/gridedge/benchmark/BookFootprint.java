package com.gridedge.benchmark;

import com.gridedge.book.BookType;
import com.gridedge.book.OrderBook;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import com.gridedge.simulation.SplitMix64;
import java.util.Locale;
import org.openjdk.jol.info.GraphLayout;

/**
 * Prints how much heap each order book implementation uses. JOL walks the object graph of the book
 * (levels, nodes, index and the orders themselves) and adds up the real object sizes of this JVM.
 *
 * <pre>./gradlew footprint</pre>
 */
public final class BookFootprint {

    private static final long MID = 5_000;

    private BookFootprint() {
    }

    public static void main(String[] args) {
        System.out.println(String.format(Locale.ROOT, "%-13s %-7s %8s %8s %14s %12s",
                "Book", "Profile", "Orders", "Levels", "Heap (bytes)", "Per order"));
        for (BookType type : BookType.values()) {
            print(type, "empty", 0, 1);
            print(type, "DENSE", 10_000, Liquidity.DENSE.tickGap);
            print(type, "SPARSE", 10_000, Liquidity.SPARSE.tickGap);
        }
    }

    private static void print(BookType type, String profile, int orders, int tickGap) {
        OrderBook book = type.create();
        SplitMix64 random = new SplitMix64(7);
        for (int id = 1; id <= orders; id++) {
            boolean buy = random.nextInt(2) == 0;
            long offset = (long) random.between(1, 100) * tickGap; // 100 levels per side
            long price = buy ? MID - offset : MID + offset;
            book.add(new Order(id, 1, id, 1, buy ? Side.BUY : Side.SELL, price, random.between(1, 20)));
        }
        long bytes = GraphLayout.parseInstance(book).totalSize();
        int levels = book.levelCount(Side.BUY) + book.levelCount(Side.SELL);
        String perOrder = orders == 0 ? "-" : String.format(Locale.ROOT, "%,d", bytes / orders);
        System.out.println(String.format(Locale.ROOT, "%-13s %-7s %,8d %,8d %,14d %12s",
                type, profile, orders, levels, bytes, perOrder));
    }
}
