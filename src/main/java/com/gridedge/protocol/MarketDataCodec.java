package com.gridedge.protocol;

import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.marketdata.MarketDataType;
import java.nio.ByteBuffer;

/**
 * Fixed-size binary encoding of market-data events: 40 bytes, little-endian.
 *
 * <pre>
 * offset size field
 *    0     1  message type (ADD=1, MODIFY=2, DELETE=3, TRADE=4)
 *    1     1  side (1=BUY, 2=SELL)
 *    2     2  reserved (0)
 *    4     4  instrument id
 *    8     8  sequence number
 *   16     8  order id
 *   24     8  price in ticks
 *   32     8  quantity in MWh
 * </pre>
 * Every field has a fixed position, so decoding a single field needs no parsing at all and the
 * longs are 8-byte aligned. Methods work at an absolute offset and leave the buffer position alone.
 */
public final class MarketDataCodec {

    public static final int MESSAGE_SIZE = 40;

    private static final int TYPE = 0;
    private static final int SIDE = 1;
    private static final int INSTRUMENT = 4;
    private static final int SEQUENCE = 8;
    private static final int ORDER_ID = 16;
    private static final int PRICE = 24;
    private static final int QUANTITY = 32;

    private MarketDataCodec() {
    }

    public static void encode(MarketDataEvent event, ByteBuffer buffer, int offset) {
        Wire.checkByteOrder(buffer);
        buffer.put(offset + TYPE, typeOf(event.type()).code());
        buffer.put(offset + SIDE, Wire.encodeSide(event.side()));
        buffer.putShort(offset + 2, (short) 0);
        buffer.putInt(offset + INSTRUMENT, event.instrumentId());
        buffer.putLong(offset + SEQUENCE, event.sequence());
        buffer.putLong(offset + ORDER_ID, event.orderId());
        buffer.putLong(offset + PRICE, event.priceTicks());
        buffer.putLong(offset + QUANTITY, event.quantity());
    }

    public static MarketDataEvent decode(ByteBuffer buffer, int offset) {
        Wire.checkByteOrder(buffer);
        return new MarketDataEvent(
                eventTypeOf(MessageType.fromCode(buffer.get(offset + TYPE))),
                buffer.getInt(offset + INSTRUMENT),
                buffer.getLong(offset + SEQUENCE),
                buffer.getLong(offset + ORDER_ID),
                Wire.decodeSide(buffer.get(offset + SIDE)),
                buffer.getLong(offset + PRICE),
                buffer.getLong(offset + QUANTITY));
    }

    /** Reads only the sequence number, without decoding the rest of the message. */
    public static long sequence(ByteBuffer buffer, int offset) {
        return buffer.getLong(offset + SEQUENCE);
    }

    private static MessageType typeOf(MarketDataType type) {
        return switch (type) {
            case ADD -> MessageType.ADD;
            case MODIFY -> MessageType.MODIFY;
            case DELETE -> MessageType.DELETE;
            case TRADE -> MessageType.TRADE;
        };
    }

    private static MarketDataType eventTypeOf(MessageType type) {
        return switch (type) {
            case ADD -> MarketDataType.ADD;
            case MODIFY -> MarketDataType.MODIFY;
            case DELETE -> MarketDataType.DELETE;
            case TRADE -> MarketDataType.TRADE;
            default -> throw new IllegalArgumentException(type + " is not a market-data message");
        };
    }
}
