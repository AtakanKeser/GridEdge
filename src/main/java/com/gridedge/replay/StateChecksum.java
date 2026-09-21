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
            checksum.addInstrument(instrument.id(), books.apply(instrument.id()), trades, positions);
        }
        return checksum.value();
    }

    /**
     * Mixes in the state of one instrument. Engines that each own some of the instruments can build
     * the same checksum as a single engine by adding their instruments in id order.
     */
    public StateChecksum addInstrument(int instrumentId, BookView book, TradeLog trades, PositionTracker positions) {
        add(instrumentId);
        for (Side side : Side.values()) {
            for (Order order : book.orders(side)) {
                add(order.orderId()).add(side.ordinal()).add(order.priceTicks()).add(order.remainingQuantity());
            }
        }
        add(trades.tradeCount(instrumentId)).add(trades.checksum(instrumentId));
        add(positions.position(instrumentId)).add(positions.realizedPnl(instrumentId));
        return this;
    }
}
