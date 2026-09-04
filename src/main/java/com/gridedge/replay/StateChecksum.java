package com.gridedge.replay;

import com.gridedge.book.BookView;
import com.gridedge.domain.Instrument;
import com.gridedge.domain.Order;
import com.gridedge.domain.Side;
import com.gridedge.risk.PositionTracker;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;

/**
 * 64-bit FNV-1a hash over a sequence of numbers.
 *
 * <p>It is used to fingerprint the complete trading state: two runs with the same checksum ended
 * with the same books, trades and positions, while a single different price, quantity or id gives
 * a different checksum. The order of the values matters.
 */
public final class StateChecksum {

    private static final long OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long PRIME = 0x100000001b3L;

    private long hash = OFFSET_BASIS;

    /** Mixes one value into the hash, byte by byte, lowest byte first. */
    public StateChecksum add(long value) {
        for (int shift = 0; shift < 64; shift += 8) {
            hash ^= (value >>> shift) & 0xFF;
            hash *= PRIME;
        }
        return this;
    }

    public long value() {
        return hash;
    }

    public static String hex(long checksum) {
        return String.format("%016x", checksum);
    }

    /**
     * Checksum of the complete trading state, instrument by instrument (in id order): every resting
     * order in priority order, the trade history and our position.
     */
    public static long compute(List<Instrument> instruments, IntFunction<BookView> books, TradeLog trades,
                               PositionTracker positions) {
        StateChecksum checksum = new StateChecksum();
        List<Instrument> byId = instruments.stream().sorted(Comparator.comparingInt(Instrument::id)).toList();
        for (Instrument instrument : byId) {
            int id = instrument.id();
            checksum.add(id);
            BookView book = books.apply(id);
            for (Side side : Side.values()) {
                for (Order order : book.orders(side)) {
                    checksum.add(order.orderId()).add(side.ordinal()).add(order.priceTicks())
                            .add(order.remainingQuantity());
                }
            }
            checksum.add(trades.tradeCount(id)).add(trades.checksum(id));
            checksum.add(positions.position(id)).add(positions.realizedPnl(id));
        }
        return checksum.value();
    }
}
