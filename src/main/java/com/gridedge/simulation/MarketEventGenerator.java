package com.gridedge.simulation;

import com.gridedge.domain.Prices;
import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.ModifyRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import java.util.ArrayDeque;
import java.util.List;

/**
 * Deterministic generator of market events: the order flow of the other market participants.
 *
 * <p>All randomness comes from one seeded {@link SplitMix64}, so the same seed always produces the
 * same event stream. The generator is open-loop: it never looks at the exchange, which keeps the
 * stream independent of how - and on how many threads - it is processed.
 *
 * <p>Every instrument has a reference price that follows a small random walk. Participants
 * <ul>
 *   <li>place passive limit orders a few ticks away from the reference price (most events);</li>
 *   <li>send aggressive orders through the reference price, which trade with resting orders;</li>
 *   <li>cancel their oldest orders and modify their newest ones.</li>
 * </ul>
 * The generator only remembers the orders it sent; some of them will have traded already, so a
 * few cancels are rejected by the exchange, just like late cancels in a real market.
 */
public final class MarketEventGenerator {

    /** Trader ids of the simulated participants start here (our strategy uses small ids). */
    public static final int FIRST_PARTICIPANT_ID = 1_001;

    private static final int MAX_LIVE_ORDERS = 20;     // per participant and instrument
    private static final int PASSIVE_MAX_OFFSET = 30;  // ticks away from the reference price
    private static final int AGGRESSIVE_MAX_OFFSET = 30;
    private static final long PRICE_MARGIN = 1_000;    // keep the reference €10 inside the exchange limits

    private final SplitMix64 random;
    private final List<SimulatedInstrument> instruments;
    private final int participants;
    private final long[] referencePrices;               // by instrument index
    private final ArrayDeque<LiveOrder>[][] liveOrders; // [participant][instrument index], oldest first
    private long nextClientOrderId = 1;

    @SuppressWarnings("unchecked")
    public MarketEventGenerator(long seed, List<SimulatedInstrument> instruments, int participants) {
        if (instruments.isEmpty() || participants <= 0) {
            throw new IllegalArgumentException("need at least one instrument and one participant");
        }
        this.random = new SplitMix64(seed);
        this.instruments = List.copyOf(instruments);
        this.participants = participants;
        this.referencePrices = new long[instruments.size()];
        this.liveOrders = new ArrayDeque[participants][instruments.size()];
        for (int i = 0; i < instruments.size(); i++) {
            referencePrices[i] = instruments.get(i).startPriceTicks();
        }
        for (int p = 0; p < participants; p++) {
            for (int i = 0; i < instruments.size(); i++) {
                liveOrders[p][i] = new ArrayDeque<>();
            }
        }
    }

    /** Generates the next market event. */
    public OrderRequest next() {
        int index = random.nextInt(instruments.size());
        moveReferencePrice(index);
        int participant = random.nextInt(participants);
        ArrayDeque<LiveOrder> own = liveOrders[participant][index];
        int traderId = FIRST_PARTICIPANT_ID + participant;
        int instrumentId = instruments.get(index).instrument().id();

        int roll = random.nextInt(100);
        if (own.size() >= MAX_LIVE_ORDERS || (roll < 20 && !own.isEmpty())) {
            LiveOrder oldest = own.pollFirst();
            return new CancelRequest(traderId, oldest.clientOrderId, instrumentId);
        }
        if (roll < 25 && !own.isEmpty()) {
            LiveOrder newest = own.peekLast();
            long newPrice = passivePrice(index, newest.side);
            return new ModifyRequest(traderId, newest.clientOrderId, instrumentId, newPrice, random.between(1, 20));
        }
        Side side = random.nextInt(2) == 0 ? Side.BUY : Side.SELL;
        boolean aggressive = roll < 40;
        long price = aggressive ? aggressivePrice(index, side) : passivePrice(index, side);
        long quantity = aggressive ? random.between(1, 15) : random.between(1, 20);
        long clientOrderId = nextClientOrderId++;
        own.addLast(new LiveOrder(clientOrderId, side));
        return new NewOrderRequest(traderId, clientOrderId, instrumentId, side, price, quantity);
    }

    /** Current reference price of an instrument (for reports and tests). */
    public long referencePrice(int instrumentIndex) {
        return referencePrices[instrumentIndex];
    }

    /** Small random walk with rare jumps, kept inside the exchange price limits. */
    private void moveReferencePrice(int index) {
        long price = referencePrices[index];
        int roll = random.nextInt(1_000);
        if (roll < 2) {
            price += random.between(-50, 50); // news: a sudden jump
        } else if (roll < 300) {
            price += random.nextInt(2) == 0 ? -1 : 1;
        }
        long low = Prices.MIN_PRICE_TICKS + PRICE_MARGIN;
        long high = Prices.MAX_PRICE_TICKS - PRICE_MARGIN;
        referencePrices[index] = Math.max(low, Math.min(high, price));
    }

    /** A price that does not cross the reference price: bids below it, asks above it. */
    private long passivePrice(int index, Side side) {
        int offset = random.between(1, PASSIVE_MAX_OFFSET);
        return side == Side.BUY ? referencePrices[index] - offset : referencePrices[index] + offset;
    }

    /** A price through the reference price, so the order takes liquidity from the book. */
    private long aggressivePrice(int index, Side side) {
        int offset = random.between(5, AGGRESSIVE_MAX_OFFSET);
        return side == Side.BUY ? referencePrices[index] + offset : referencePrices[index] - offset;
    }

    /** What the generator remembers about an order it sent. */
    private record LiveOrder(long clientOrderId, Side side) {
    }
}
