package com.gridedge.replay;

import com.gridedge.protocol.MarketDataCodec;
import com.gridedge.protocol.MessageType;
import com.gridedge.protocol.OrderCodec;
import com.gridedge.protocol.Wire;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Binary file format for a recording: a sequence of fixed 64-byte frames.
 *
 * <pre>
 * offset size field
 *    0     8  recorder sequence number
 *    8     8  timestamp in nanoseconds
 *   16    48  the message: an OrderCodec message, or a MarketDataCodec message plus 8 bytes padding
 * </pre>
 * The first byte of the message tells which codec wrote it. All frames go through one reusable
 * 64 KB buffer, so writing or reading a journal needs no per-event buffers.
 */
public final class EventJournal {

    public static final int FRAME_SIZE = 64;

    private static final int MESSAGE = 16;
    private static final int FRAMES_PER_BUFFER = 1_024;

    private EventJournal() {
    }

    public static void write(Path file, List<RecordedEvent> events) throws IOException {
        ByteBuffer buffer = newBuffer();
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            for (RecordedEvent event : events) {
                if (!buffer.hasRemaining()) {
                    writeFully(channel, buffer);
                }
                encodeFrame(event, buffer, buffer.position());
                buffer.position(buffer.position() + FRAME_SIZE);
            }
            writeFully(channel, buffer);
        }
    }

    public static List<RecordedEvent> read(Path file) throws IOException {
        List<RecordedEvent> events = new ArrayList<>();
        ByteBuffer buffer = newBuffer();
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            if (channel.size() % FRAME_SIZE != 0) {
                throw new IOException("corrupt journal: " + channel.size() + " bytes is not a whole number of frames");
            }
            int read;
            do {
                read = channel.read(buffer);
                buffer.flip();
                while (buffer.remaining() >= FRAME_SIZE) {
                    events.add(decodeFrame(buffer, buffer.position()));
                    buffer.position(buffer.position() + FRAME_SIZE);
                }
                buffer.compact(); // keeps a partly read frame for the next round
            } while (read >= 0);
        }
        return events;
    }

    static void encodeFrame(RecordedEvent event, ByteBuffer buffer, int offset) {
        buffer.putLong(offset, event.sequence());
        buffer.putLong(offset + 8, event.timestampNanos());
        switch (event) {
            case RecordedEvent.Request request ->
                    OrderCodec.encode(request.request(), request.sequence(), buffer, offset + MESSAGE);
            case RecordedEvent.MarketData marketData -> {
                MarketDataCodec.encode(marketData.event(), buffer, offset + MESSAGE);
                buffer.putLong(offset + MESSAGE + MarketDataCodec.MESSAGE_SIZE, 0); // padding
            }
        }
    }

    static RecordedEvent decodeFrame(ByteBuffer buffer, int offset) {
        long sequence = buffer.getLong(offset);
        long timestamp = buffer.getLong(offset + 8);
        MessageType type = MessageType.fromCode(buffer.get(offset + MESSAGE));
        return type.isMarketData()
                ? new RecordedEvent.MarketData(sequence, timestamp, MarketDataCodec.decode(buffer, offset + MESSAGE))
                : new RecordedEvent.Request(sequence, timestamp, OrderCodec.decode(buffer, offset + MESSAGE));
    }

    private static ByteBuffer newBuffer() {
        return ByteBuffer.allocateDirect(FRAME_SIZE * FRAMES_PER_BUFFER).order(Wire.BYTE_ORDER);
    }

    private static void writeFully(FileChannel channel, ByteBuffer buffer) throws IOException {
        buffer.flip();
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
        buffer.clear();
    }
}
