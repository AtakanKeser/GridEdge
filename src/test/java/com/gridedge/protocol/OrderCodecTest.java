package com.gridedge.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.ModifyRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.marketdata.MarketDataEvent;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrderCodecTest {

    private final ByteBuffer buffer = Wire.allocate(3 * OrderCodec.MESSAGE_SIZE);

    @Test
    void everyRequestTypeSurvivesARoundTrip() {
        List<OrderRequest> requests = List.of(
                new NewOrderRequest(1_001, 17, 3, Side.SELL, -1_250, 20),
                new CancelRequest(1_001, 17, 3),
                new ModifyRequest(1_002, 18, 4, 5_010, 7));

        for (int i = 0; i < requests.size(); i++) {
            OrderCodec.encode(requests.get(i), 100 + i, buffer, i * OrderCodec.MESSAGE_SIZE);
        }
        for (int i = 0; i < requests.size(); i++) {
            assertEquals(requests.get(i), OrderCodec.decode(buffer, i * OrderCodec.MESSAGE_SIZE));
            assertEquals(100 + i, OrderCodec.sequence(buffer, i * OrderCodec.MESSAGE_SIZE));
        }
    }

    @Test
    void carriesTypeSideOrderIdPriceAndQuantityAtFixedOffsets() {
        OrderCodec.encode(new NewOrderRequest(7, 123_456, 2, Side.BUY, 4_980, 10), 5, buffer, 0);

        assertEquals(MessageType.NEW_ORDER.code(), buffer.get(0));
        assertEquals(1, buffer.get(1));              // BUY
        assertEquals(7, buffer.getInt(4));           // trader
        assertEquals(2, buffer.getInt(8));           // instrument
        assertEquals(5, buffer.getLong(16));         // sequence
        assertEquals(123_456, buffer.getLong(24));   // client order id
        assertEquals(4_980, buffer.getLong(32));     // price
        assertEquals(10, buffer.getLong(40));        // quantity
    }

    @Test
    void refusesMarketDataMessages() {
        MarketDataCodec.encode(MarketDataEvent.delete(1, 1, 1, Side.BUY, 1), buffer, 0);

        assertThrows(IllegalArgumentException.class, () -> OrderCodec.decode(buffer, 0));
    }
}
