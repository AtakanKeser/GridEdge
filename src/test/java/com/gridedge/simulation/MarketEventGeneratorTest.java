package com.gridedge.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gridedge.domain.Instrument;
import com.gridedge.domain.Prices;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.ModifyRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MarketEventGeneratorTest {

    private static final List<SimulatedInstrument> INSTRUMENTS = List.of(
            new SimulatedInstrument(Instrument.of(1, "DK1-2026-10-01-14:00"), Prices.toTicks("50.00")),
            new SimulatedInstrument(Instrument.of(2, "DE-2026-10-01-13:00"), Prices.toTicks("-5.00")));

    @Test
    void sameSeedProducesTheSameStream() {
        assertEquals(generate(42, 10_000), generate(42, 10_000));
    }

    @Test
    void differentSeedsProduceDifferentStreams() {
        assertNotEquals(generate(1, 1_000), generate(2, 1_000));
    }

    @Test
    void mixesNewOrdersCancelsAndModifies() {
        List<OrderRequest> events = generate(3, 10_000);

        long newOrders = events.stream().filter(NewOrderRequest.class::isInstance).count();
        long cancels = events.stream().filter(CancelRequest.class::isInstance).count();
        long modifies = events.stream().filter(ModifyRequest.class::isInstance).count();

        assertTrue(newOrders > 4_000, "new orders: " + newOrders);
        assertTrue(cancels > 1_000, "cancels: " + cancels);
        assertTrue(modifies > 100, "modifies: " + modifies);
    }

    @Test
    void cancelsAndModifiesOnlyReferToOrdersItSent() {
        Set<String> sent = new HashSet<>();
        for (OrderRequest event : generate(4, 10_000)) {
            String key = event.traderId() + "/" + event.clientOrderId();
            if (event instanceof NewOrderRequest) {
                sent.add(key);
            } else {
                assertTrue(sent.contains(key), "unknown order " + key);
            }
        }
    }

    @Test
    void pricesStayWithinTheExchangeLimitsAndGoNegative() {
        boolean sawNegativePrice = false;
        for (OrderRequest event : generate(5, 20_000)) {
            if (event instanceof NewOrderRequest order) {
                assertTrue(Prices.isWithinExchangeLimits(order.priceTicks()));
                assertTrue(order.quantity() > 0);
                sawNegativePrice |= order.priceTicks() < 0;
            }
        }
        assertTrue(sawNegativePrice);
    }

    @Test
    void ordersComeFromSimulatedParticipants() {
        for (OrderRequest event : generate(6, 1_000)) {
            assertTrue(event.traderId() >= MarketEventGenerator.FIRST_PARTICIPANT_ID);
        }
    }

    private static List<OrderRequest> generate(long seed, int count) {
        MarketEventGenerator generator = new MarketEventGenerator(seed, INSTRUMENTS, 5);
        List<OrderRequest> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            events.add(generator.next());
        }
        return events;
    }
}
