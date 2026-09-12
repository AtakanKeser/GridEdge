package com.gridedge.protocol;

/** Type of a binary message, stored in its first byte. */
public enum MessageType {
    // Market data (MarketDataCodec)
    ADD(1),
    MODIFY(2),
    DELETE(3),
    TRADE(4),
    // Order entry (OrderCodec)
    NEW_ORDER(10),
    CANCEL_ORDER(11),
    MODIFY_ORDER(12);

    private static final MessageType[] BY_CODE = new MessageType[256];

    static {
        for (MessageType type : values()) {
            BY_CODE[type.code] = type;
        }
    }

    private final byte code;

    MessageType(int code) {
        this.code = (byte) code;
    }

    public byte code() {
        return code;
    }

    /** @throws IllegalArgumentException for an unknown code */
    public static MessageType fromCode(byte code) {
        MessageType type = BY_CODE[code & 0xFF];
        if (type == null) {
            throw new IllegalArgumentException("unknown message type " + code);
        }
        return type;
    }

    public boolean isMarketData() {
        return code < NEW_ORDER.code;
    }
}
