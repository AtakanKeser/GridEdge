package com.gridedge.protocol;

import com.gridedge.domain.Side;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Small helpers shared by the codecs: byte order, and how a side is written on the wire. */
public final class Wire {

    /** Every GridEdge message is little-endian, the native order of x86 and ARM. */
    public static final ByteOrder BYTE_ORDER = ByteOrder.LITTLE_ENDIAN;

    static final byte NO_SIDE = 0;
    static final byte BUY = 1;
    static final byte SELL = 2;

    private Wire() {
    }

    /** A heap buffer in the protocol's byte order. */
    public static ByteBuffer allocate(int capacity) {
        return ByteBuffer.allocate(capacity).order(BYTE_ORDER);
    }

    static void checkByteOrder(ByteBuffer buffer) {
        if (buffer.order() != BYTE_ORDER) {
            throw new IllegalArgumentException("GridEdge messages are little-endian; use Wire.allocate()");
        }
    }

    static byte encodeSide(Side side) {
        return side == null ? NO_SIDE : side == Side.BUY ? BUY : SELL;
    }

    static Side decodeSide(byte code) {
        return switch (code) {
            case NO_SIDE -> null;
            case BUY -> Side.BUY;
            case SELL -> Side.SELL;
            default -> throw new IllegalArgumentException("unknown side " + code);
        };
    }
}
