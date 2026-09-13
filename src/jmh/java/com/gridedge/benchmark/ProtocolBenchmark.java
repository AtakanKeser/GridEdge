package com.gridedge.benchmark;

import com.gridedge.domain.Side;
import com.gridedge.exchange.NewOrderRequest;
import com.gridedge.exchange.OrderRequest;
import com.gridedge.marketdata.MarketDataEvent;
import com.gridedge.protocol.MarketDataCodec;
import com.gridedge.protocol.OrderCodec;
import com.gridedge.protocol.Wire;
import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

/** Encoding and decoding cost of the fixed-size binary messages, into a reused buffer. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class ProtocolBenchmark {

    private final ByteBuffer buffer = Wire.allocate(64);
    private final ByteBuffer directBuffer = ByteBuffer.allocateDirect(64).order(Wire.BYTE_ORDER);
    private final MarketDataEvent event = MarketDataEvent.trade(3, 1_234_567, 3_000_000_042L, Side.BUY, -1_250, 7);
    private final OrderRequest order = new NewOrderRequest(1_001, 42, 3, Side.SELL, 5_010, 12);
    private long sequence;

    @Setup
    public void encodeOnce() {
        MarketDataCodec.encode(event, buffer, 0);
        MarketDataCodec.encode(event, directBuffer, 0);
    }

    @Benchmark
    public ByteBuffer encodeMarketData() {
        MarketDataCodec.encode(event, buffer, 0);
        return buffer;
    }

    @Benchmark
    public MarketDataEvent decodeMarketData() {
        return MarketDataCodec.decode(buffer, 0);
    }

    @Benchmark
    public ByteBuffer encodeMarketDataDirect() {
        MarketDataCodec.encode(event, directBuffer, 0);
        return directBuffer;
    }

    @Benchmark
    public MarketDataEvent decodeMarketDataDirect() {
        return MarketDataCodec.decode(directBuffer, 0);
    }

    @Benchmark
    public long readSequenceOnly() {
        return MarketDataCodec.sequence(buffer, 0);
    }

    @Benchmark
    public ByteBuffer encodeOrder() {
        OrderCodec.encode(order, ++sequence, buffer, 0);
        return buffer;
    }
}
