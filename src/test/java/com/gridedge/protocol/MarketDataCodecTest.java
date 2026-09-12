package com.gridedge.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gridedge.domain.Side;
import com.gridedge.marketdata.MarketDataEvent;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarketDataCodecTest {

    private final ByteBuffer buffer = Wire.allocate(4 * MarketDataCodec.MESSAGE_SIZE);

    @Test
    void everyEventTypeSurvivesARoundTrip() {
        List<MarketDataEvent> events = List.of(
                MarketDataEvent.add(3, 1, 3_000_000_001L, Side.BUY, 4_980, 10),
                MarketDataEvent.modify(3, 2, 3_000_000_001L, Side.BUY, 4_980, 6),
                MarketDataEvent.trade(3, 3, 3_000_000_001L, Side.SELL, 4_980, 4),
                MarketDataEvent.delete(3, 4, 3_000_000_001L, Side.BUY, 4_980));

        for (int i = 0; i < events.size(); i++) {
            MarketDataCodec.encode(events.get(i), buffer, i * MarketDataCodec.MESSAGE_SIZE);
        }
        for (int i = 0; i < events.size(); i++) {
            assertEquals(events.get(i), MarketDataCodec.decode(buffer, i * MarketDataCodec.MESSAGE_SIZE));
        }
    }

    @Test
    void negativePricesSurvive() {
        MarketDataEvent event = MarketDataEvent.add(9, 77, 5, Side.SELL, -50_000, 1);

        MarketDataCodec.encode(event, buffer, 0);

        assertEquals(event, MarketDataCodec.decode(buffer, 0));
    }

    @Test
    void fieldsSitAtTheirDocumentedOffsetsInLittleEndian() {
        MarketDataCodec.encode(MarketDataEvent.trade(0x01020304, 0x1122334455667788L, 7, Side.SELL, -1, 5), buffer, 0);

        assertEquals(MessageType.TRADE.code(), buffer.get(0));
        assertEquals(2, buffer.get(1));             // SELL
        assertEquals(0x04, buffer.get(4));          // lowest byte of the instrument id comes first
        assertEquals((byte) 0x88, buffer.get(8));   // lowest byte of the sequence comes first
        assertEquals(0x1122334455667788L, MarketDataCodec.sequence(buffer, 0));
        assertEquals(-1L, buffer.getLong(24));      // price
    }

    @Test
    void worksAtAnyOffsetWithoutMovingThePosition() {
        MarketDataEvent event = MarketDataEvent.delete(1, 42, 9, Side.BUY, 100);

        MarketDataCodec.encode(event, buffer, 2 * MarketDataCodec.MESSAGE_SIZE);

        assertEquals(0, buffer.position());
        assertEquals(event, MarketDataCodec.decode(buffer, 2 * MarketDataCodec.MESSAGE_SIZE));
    }

    @Test
    void refusesBigEndianBuffers() {
        ByteBuffer bigEndian = ByteBuffer.allocate(64).order(ByteOrder.BIG_ENDIAN);
        MarketDataEvent event = MarketDataEvent.delete(1, 1, 1, Side.BUY, 1);

        assertThrows(IllegalArgumentException.class, () -> MarketDataCodec.encode(event, bigEndian, 0));
    }

    @Test
    void refusesUnknownMessageTypes() {
        buffer.put(0, (byte) 99);

        assertThrows(IllegalArgumentException.class, () -> MarketDataCodec.decode(buffer, 0));
    }
}
