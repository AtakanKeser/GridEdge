package com.gridedge.protocol;

import com.gridedge.domain.Side;
import com.gridedge.exchange.CancelRequest;
import com.gridedge.exchange.ModifyRequest;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import java.nio.ByteBuffer;

/**
 * Fixed-size binary encoding of order entry messages: 48 bytes, little-endian.
 *
 * <pre>
 * offset size field
 *    0     1  message type (NEW_ORDER=10, CANCEL_ORDER=11, MODIFY_ORDER=12)
 *    1     1  side (1=BUY, 2=SELL, 0 for cancel and modify)
 *    2     2  reserved (0)
 *    4     4  trader id
 *    8     4  instrument id
 *   12     4  reserved (0)
 *   16     8  sequence number of the message
 *   24     8  client order id
 *   32     8  price in ticks (new price for a modify, 0 for a cancel)
 *   40     8  quantity in MWh (new quantity for a modify, 0 for a cancel)
 * </pre>
 */
public final class OrderCodec {

    public static final int MESSAGE_SIZE = 48;

    private static final int TYPE = 0;
    private static final int SIDE = 1;
    private static final int TRADER = 4;
    private static final int INSTRUMENT = 8;
    private static final int SEQUENCE = 16;
    private static final int CLIENT_ORDER_ID = 24;
    private static final int PRICE = 32;
    private static final int QUANTITY = 40;

    private OrderCodec() {
    }

    public static void encode(OrderRequest request, long sequence, ByteBuffer buffer, int offset) {
        Wire.checkByteOrder(buffer);
        MessageType type;
        Side side = null;
        long price = 0;
        long quantity = 0;
        switch (request) {
            case NewOrderRequest order -> {
                type = MessageType.NEW_ORDER;
                side = order.side();
                price = order.priceTicks();
                quantity = order.quantity();
            }
            case CancelRequest cancel -> type = MessageType.CANCEL_ORDER;
            case ModifyRequest modify -> {
                type = MessageType.MODIFY_ORDER;
                price = modify.newPriceTicks();
                quantity = modify.newQuantity();
            }
        }
        buffer.put(offset + TYPE, type.code());
        buffer.put(offset + SIDE, Wire.encodeSide(side));
        buffer.putShort(offset + 2, (short) 0);
        buffer.putInt(offset + TRADER, request.traderId());
        buffer.putInt(offset + INSTRUMENT, request.instrumentId());
        buffer.putInt(offset + 12, 0);
        buffer.putLong(offset + SEQUENCE, sequence);
        buffer.putLong(offset + CLIENT_ORDER_ID, request.clientOrderId());
        buffer.putLong(offset + PRICE, price);
        buffer.putLong(offset + QUANTITY, quantity);
    }

    public static OrderRequest decode(ByteBuffer buffer, int offset) {
        Wire.checkByteOrder(buffer);
        int traderId = buffer.getInt(offset + TRADER);
        int instrumentId = buffer.getInt(offset + INSTRUMENT);
        long clientOrderId = buffer.getLong(offset + CLIENT_ORDER_ID);
        long price = buffer.getLong(offset + PRICE);
        long quantity = buffer.getLong(offset + QUANTITY);
        return switch (MessageType.fromCode(buffer.get(offset + TYPE))) {
            case NEW_ORDER -> new NewOrderRequest(traderId, clientOrderId, instrumentId,
                    Wire.decodeSide(buffer.get(offset + SIDE)), price, quantity);
            case CANCEL_ORDER -> new CancelRequest(traderId, clientOrderId, instrumentId);
            case MODIFY_ORDER -> new ModifyRequest(traderId, clientOrderId, instrumentId, price, quantity);
            default -> throw new IllegalArgumentException("not an order entry message");
        };
    }

    /** Reads only the sequence number of an encoded message. */
    public static long sequence(ByteBuffer buffer, int offset) {
        return buffer.getLong(offset + SEQUENCE);
    }
}
