# GridEdge

[![CI](https://github.com/AtakanKeser/GridEdge/actions/workflows/ci.yml/badge.svg)](https://github.com/AtakanKeser/GridEdge/actions/workflows/ci.yml)

Low-latency electricity-market trading engine and exchange simulator in Java 21.

GridEdge simulates the core of an electronic trading stack for European power contracts - from
the market-data feed through strategy and risk to the matching engine and back - and uses it to
measure correctness, latency, throughput, memory allocation and concurrency trade-offs. Every run
is deterministic: the same seed produces the same trades, positions and order books, down to a
64-bit state checksum, no matter whether it runs on one thread or eight.

```
Market Data → Order Book → Trading Strategy → Risk Engine → Order Gateway
            → Simulated Exchange → Matching Engine → ACK / FILL / CANCEL
```

A contract such as `DK1-2026-10-01-14:00` is the delivery of electricity in the DK1 bidding zone
(western Denmark) between 14:00 and 15:00 local time. Traders send orders like
`BUY 10 MWh @ €49.80`; prices are stored as integer ticks (`€50.23` → `5023`), and negative
prices, common on windy or sunny days, are ordinary prices.

## Highlights

- **Matching** with price-time priority: exact and partial fills, sweeps over several price
  levels, cancel in O(1) by order id, modify as cancel + new order, negative prices.
- **Two order books behind one interface** - sorted `TreeMap`s vs an array-based price ladder -
  that pass the same test suites and a differential fuzz test, and are compared with JMH on dense
  and sparse books.
- **Pre-trade risk**: order size, projected position (including open orders), open-order count,
  price bounds, a lock-free kill switch and market-data health.
- **Market-by-order feed** with sequence numbers, gap detection (`STALE`) and snapshot recovery
  that buffers the events published while the snapshot is on its way.
- **Market maker** that prices off the other participants' best bid and ask and skews its quotes
  against its inventory.
- **Deterministic simulation** of 1M+ market events, an event recorder, a 64-byte binary journal
  and a replay engine that verifies the state checksum.
- **Concurrency**: producer/engine pipeline over `ArrayBlockingQueue` or a lock-free SPSC ring
  buffer, and instruments partitioned over engine threads - with identical checksums.
- **Profiling and optimisation**: JFR analysis and measured hot-path changes -
  +28 % / +46 % throughput and -63 % / -68 % allocation per event.

## Quick start

Requires Java 21 (Gradle downloads one automatically if it is missing).

```bash
./gradlew test                                              # 301 tests
./gradlew run --args="--events 1000000"                     # deterministic simulation
./gradlew run --args="--events 1000000 --book price-ladder" # other order book, same result
./gradlew run --args="--events 1000000 --mode partitioned --threads 4"
./gradlew run --args="--events 1000000 --loss 0.0001"       # lose market data, recover
./gradlew run --args="--events 1000000 --journal build/run.journal"  # record, replay, verify
./gradlew jmh                                               # benchmarks (docs/BENCHMARKS.md)
./gradlew footprint                                         # heap footprint of both books
./gradlew profile                                           # run under Java Flight Recorder
```

| Option | Values | Default |
|---|---|---|
| `--events` | number of market events | 1000000 |
| `--seed` | random seed of the market | 42 |
| `--book` | `tree-map`, `price-ladder` | `tree-map` |
| `--mode` | `single`, `pipeline`, `partitioned` | `single` |
| `--queue` | `spsc`, `blocking` (pipeline and partitioned modes) | `spsc` |
| `--threads` | engine threads in partitioned mode | 4 |
| `--loss` | share of market-data messages lost, e.g. `0.0001` | 0 |
| `--journal` | file to write the recording to, then replay and verify | - |

## Final simulation

`./gradlew run --args="--events 1000000"` - one million market events from eight simulated
participants on 16 contracts (DK1, DK2 and German hours and quarter-hours of 1 October 2026),
with our market maker quoting on all of them:

```
GridEdge simulation
  mode                 single
  seed                 42
  order book           TREE_MAP
  market events        1,000,000
  requests processed   1,284,976
  trades               211,893
  traded volume        1,069,278 MWh
  strategy orders      143,599 (risk rejects: 0)
  market-data loss     0.0000% of messages: 0 gaps, 0 snapshot recoveries
  net position         +1 MWh
  realized PnL         €-763.47
  state checksum       b62a07237cb80329
  elapsed              0.84 s (1,187,389 events/s)

Instrument                Position  Realized PnL   Best bid   Best ask  Orders
DK1-2026-10-01-12:00            +4        -48.84      45.20      45.29     104
DK1-2026-10-01-13:00            -1        -62.72      54.81      54.82      98
DK1-2026-10-01-14:00            -2        -30.68      51.41      51.46      82
DK1-2026-10-01-15:00            +0        -13.37      48.99      49.09     106
DK2-2026-10-01-12:00            +4        -17.68      60.47      60.61      78
DK2-2026-10-01-13:00            +1        -34.00      60.85      60.87     104
DK2-2026-10-01-14:00            +2        -85.57      61.69      61.78     107
DK2-2026-10-01-15:00            -5        -39.89      57.38      57.48      75
DE-2026-10-01-12:00             -1        -33.42       5.62       5.65     100
DE-2026-10-01-13:00             +2        -62.83     -10.22     -10.20     104
DE-2026-10-01-14:00             -3        -71.08     -16.13     -15.98      82
DE-2026-10-01-15:00             +1        -18.91       1.72       1.78     100
DE-2026-10-01-13:00-QH          +0        -43.12      -8.08      -8.05     124
DE-2026-10-01-13:15-QH          -3        -57.88      -6.87      -6.79      94
DE-2026-10-01-13:30-QH          +2        -48.76      -2.47      -2.43     113
DE-2026-10-01-13:45-QH          +0        -94.72      -5.51      -5.50     100
```

The German midday contracts trade below zero, as they do on sunny days. The strategy stays close to
flat on every contract; its realized PnL is slightly negative because the simulated aggressive
orders move through its quotes (adverse selection) - the point of the project is the engine, not
the alpha.

The same run in every mode gives exactly the same state checksum:

| 1,000,000 events | Order book | Checksum | Elapsed |
|---|---|---|---:|
| single thread | TreeMap | `b62a07237cb80329` | 0.84 s |
| single thread | price ladder | `b62a07237cb80329` | 0.52 s |
| producer + engine thread (SPSC ring buffer) | TreeMap | `b62a07237cb80329` | 0.74 s |
| 4 engine threads | TreeMap | `b62a07237cb80329` | 0.53 s |
| 8 engine threads | price ladder | `b62a07237cb80329` | 0.45 s |
| replay from the binary journal (2,667,547 events, 171 MB) | TreeMap | `b62a07237cb80329` | - |

With `--loss 0.0001` one in ten thousand market-data messages is lost on the way to our gateway:
the gateway detected 130 gaps and repaired every one of them with a snapshot (130 recoveries,
checksum `a4d9d41cd026de51`, again the same on every run).

Ten million events (one run each, fresh JVM, checksum `f1b17434e5602ee7` in every row):

| 10,000,000 events | TreeMap book | Price ladder |
|---|---:|---:|
| single thread | 5.67 s (1.8 M events/s) | 4.04 s (2.5 M events/s) |
| producer + engine thread | - | 4.58 s |
| 2 engine threads | 3.42 s | 2.60 s |
| 4 engine threads | **1.85 s (5.4 M events/s)** | 2.10 s (4.8 M events/s) |
| 8 engine threads | 2.86 s | 2.56 s |

Four engine threads are three times faster than one. Eight are slower than four on this laptop
(8 performance + 2 efficiency cores): nine busy-spinning threads compete for the cores, and the
single producer thread that generates and routes every event is the bottleneck.

## Architecture

```mermaid
flowchart LR
    subgraph venue["Simulated exchange"]
        GEN["Market event generator<br/>(other participants)"]
        EX["SimulatedExchange<br/>validation · order ids · reports"]
        ME["MatchingEngine<br/>price-time priority"]
        OB[("Order book<br/>TreeMap or price ladder")]
        PUB["MarketDataPublisher<br/>ADD · MODIFY · DELETE · TRADE"]
        GEN --> EX --> ME --> OB
        ME --> PUB
    end
    subgraph trading["Our trading system"]
        MDG["MarketDataGateway<br/>local books · gaps · snapshots"]
        STR["MarketMakingStrategy<br/>fair value · inventory skew"]
        OGW["OrderGateway"]
        RISK["RiskEngine<br/>limits · kill switch · feed health"]
        POS["PositionTracker<br/>position · PnL"]
    end
    PUB -- "sequenced feed" --> MDG
    MDG -- "book updates" --> STR
    STR -- "quotes / cancels" --> OGW
    OGW -- "pre-trade check" --> RISK
    OGW -- "approved requests" --> EX
    EX -- "ACK / FILL / CANCEL" --> OGW
    RISK --> POS
    EX -. "snapshot after a gap" .-> MDG
```

The `TradingEngine` runs both sides on one thread and drives them one request at a time through a
FIFO queue. No component calls the exchange directly: the order gateway only queues requests, so
there is no re-entrancy and every run is reproducible.

| Package | What is inside |
|---|---|
| `domain` | `Side`, `Order`, `Trade`, `ExecutionReport`, power `Instrument`s (zones DK1/DK2/DE, hourly and quarter-hourly), integer `Prices` |
| `book` | `PriceLevel` (FIFO doubly linked list), `TreeMapOrderBook`, `PriceLadderOrderBook`, `MatchingEngine` |
| `exchange` | `SimulatedExchange`, order requests (new / cancel / modify), execution and trade listeners |
| `marketdata` | market-by-order events, `MarketDataPublisher`, `MarketDataGateway` with gap detection and snapshot recovery |
| `strategy` | `MarketMakingStrategy` with inventory skew |
| `risk` | `RiskEngine`, `RiskLimits`, `KillSwitch`, `PositionTracker` |
| `gateway` | `OrderGateway`: risk checks before anything leaves |
| `engine` | `TradingEngine`: exchange + trading system on one thread |
| `simulation` | seeded market event generator, lossy feed, simulation runner and report |
| `replay` | `EventRecorder`, binary `EventJournal`, `ReplayEngine`, `StateChecksum` |
| `protocol` | fixed-size little-endian message codecs on `ByteBuffer` |
| `concurrent` | `SpscRingBuffer`, pipelined and partitioned simulations |
| `util` | `LongHashMap`: open-addressing map with primitive keys |

## How it works

### Prices, quantities and contracts

Prices are `long` ticks of €0.01, quantities whole MWh - no floating point on the trading path.
The exchange accepts -€500 to €4,000/MWh. `Prices.NO_PRICE` (`Long.MIN_VALUE`) marks a missing
price, because 0 and -1 are valid power prices. Instruments are parsed from symbols such as
`DK1-2026-10-01-14:00` or `DE-2026-10-01-14:15-QH`, and a delivery period must start on a full
hour (hourly) or quarter-hour (quarter-hourly) boundary.

### Order books

Orders at one price wait in a `PriceLevel`: a doubly linked list with `head`, `tail` and the total
quantity, so appending, filling the head and cancelling from the middle are all O(1). Both books
keep an `orderId → node` index, so a cancel finds its node in O(1) and unlinks it.

| | `TreeMapOrderBook` | `PriceLadderOrderBook` |
|---|---|---|
| price levels | two `TreeMap`s (bids high→low, asks low→high) | two arrays, slot = price − min price |
| find a level | O(log L), boxed `Long` key | O(1) array access |
| best price | cached best level, O(1) | cached best slot, O(1) |
| best level empties | next tree entry | scan to the next non-empty slot |
| memory | grows with the levels (184 B empty) | whole price range up front (3.6 MB) |

A differential test runs 100,000 random operations against both books and compares every query
after every step, and the same contract tests run for both.

### Matching engine

An incoming limit order trades against the opposite side while the best opposite price is
acceptable: best price first, then oldest order first, always at the resting order's price.
What is left rests in the book. Cancel removes a resting order in O(1); modify is cancel + new
order, so the order loses its time priority and may trade at once if its new price crosses.
Duplicate ids, non-positive quantities and foreign instruments are refused before anything changes.

### Simulated exchange

The exchange validates requests (unknown instrument, invalid quantity, price outside the limits,
duplicate client order id, unknown order) and answers with `REJECT`, or assigns an exchange order
id and runs the matching engine. Owners of orders get `ACK`, `PARTIAL_FILL`, `FILL` and `CANCELED`
reports; clients refer to their orders by their own client order id, as in FIX. Every book change
is published as a sequenced market-by-order event. Order and trade ids come from per-instrument
ranges, so they do not depend on how instruments are interleaved.

### Market data, gaps and snapshot recovery

The feed has one sequence per instrument, increasing by exactly one. `MarketDataGateway`
rebuilds a local copy of every book from `ADD` / `MODIFY` / `DELETE` events (`TRADE` is
informational) and notifies the strategy once per exchange transaction, never with a half-applied
book. When a sequence number is missing, the instrument goes `STALE`: the strategy pulls its
quotes, the risk engine blocks new orders, and the gateway asks for a snapshot while buffering
every incremental event. The snapshot is taken between two requests, so it matches the feed
exactly, and arrives a few market events later. The gateway then rebuilds the book, drops buffered
events already contained in the snapshot, applies the newer ones and goes `LIVE` again - or asks
once more if the buffer still has a hole.

### Strategy

`MarketMakingStrategy` computes a fair value from the best bid and ask of the *other* participants
(its own quotes are found in the book by order id and ignored), skews it by `skew × position` and
quotes `fair ± half-spread`, never crossing the market. When the wanted price changes it cancels
first and then sends new quotes, so a new quote can never trade with an old one of its own. At the
inventory limit it only quotes the side that reduces the position.

### Risk engine

Every new order is checked before it leaves: kill switch, market-data health, maximum order size,
price bounds, maximum open orders and the *projected* position - current position plus every open
order on the same side, as if all of them filled. Cancels are never blocked. The kill switch is a
single `volatile` field, so any thread can stop trading without locks. Fills update the
`PositionTracker`, which keeps average-cost realized and unrealized PnL.

### Determinism, recording and replay

The market is an open-loop, seeded generator (SplitMix64, written out so the numbers do not
depend on the JDK version); lost market data is drawn from a per-instrument random stream. With a
single-threaded engine loop, the same seed gives the same run. `EventRecorder` records every
request that enters the exchange and every market-data event; `EventJournal` writes them as
64-byte frames; `ReplayEngine` feeds the recorded requests into a fresh exchange, rebuilds trades
and positions, and compares every recorded feed event with the replayed one. `StateChecksum`
(FNV-1a over every resting order, the trade history and the positions) proves the result is the
same.

### Binary protocol

Market-data messages are 40 bytes and order entry messages 48 bytes, little-endian, with every
field at a fixed offset (type, side, instrument, sequence, order id, price, quantity). Encoding
into a reused `ByteBuffer` takes about 4 ns and reading a single field about 1 ns.

### Concurrency

```mermaid
flowchart LR
    P["producer thread<br/>market event generator"]
    P -- "SPSC ring buffer" --> E0["engine thread 0<br/>instruments 1, 5, 9, 13"]
    P -- "SPSC ring buffer" --> E1["engine thread 1<br/>instruments 2, 6, 10, 14"]
    P -- "SPSC ring buffer" --> E2["engine thread 2<br/>instruments 3, 7, 11, 15"]
    P -- "SPSC ring buffer" --> E3["engine thread 3<br/>instruments 4, 8, 12, 16"]
    K["kill switch (volatile)"] -.- E0 & E1 & E2 & E3
```

- **Pipeline**: a producer thread generates market events and an engine thread processes them.
- **SPSC ring buffer**: one producer and one consumer, so no locks and no CAS. The producer writes
  the slot and publishes the new tail with a release store; the consumer reads the tail with an
  acquire load before it reads the slot - a happens-before edge under the Java Memory Model. Head
  and tail sit on separate cache lines to avoid false sharing.
- **Partitioning**: every instrument belongs to exactly one engine thread (single writer), so the
  engines need no locks; the only shared state is the kill switch. Because instruments do not
  influence each other, every thread count gives exactly the single-threaded checksum.

## Performance

Measured with JMH 1.37 on an Apple M1 Pro (10 cores, 16 GB) with OpenJDK 21, after the
optimisations of step 29; error bars, allocation figures, older runs and raw JSON are in
[docs/BENCHMARKS.md](docs/BENCHMARKS.md).

### TreeMap book vs price ladder

| | TreeMap dense | TreeMap sparse | Ladder dense | Ladder sparse |
|---|---:|---:|---:|---:|
| add an order (book of 10,000) | 26.4 ns | 25.7 ns | 23.3 ns | 22.6 ns |
| cancel an order | 11.1 ns | 11.3 ns | 9.9 ns | 10.0 ns |
| read best bid and best ask | 0.95 ns | 0.95 ns | 0.93 ns | 0.94 ns |
| sweep 20 price levels (80 fills) | 1,301 ns | 1,212 ns | **1,055 ns** | 1,798 ns |
| matching engine, realistic order flow | 14.7 M ops/s | 11.5 M ops/s | **23.9 M ops/s** | 12.2 M ops/s |
| matching latency p50 / p99 | 41 / 167 ns | 42 / 250 ns | 42 / 167 ns | 42 / 1,500 ns |
| heap: empty book / per order | 184 B / 160 B | | 3.6 MB / 159 B | |

"Dense" books have their price levels one tick apart, "sparse" ones fifty ticks apart. The ladder
wins on dense books because a price is an array index; on sparse books it has to scan empty slots
whenever the best level empties, loses its edge and gets a much longer latency tail - and it
reserves memory for the whole price range up front.

### Whole engine

| One market event through exchange, feed, local books, strategy and risk | Throughput | Allocation |
|---|---:|---:|
| TreeMap book | 2.12 ± 0.05 M events/s | 387 B/event |
| price ladder | 3.09 ± 0.24 M events/s | 331 B/event |

### Threads and messages

| | |
|---|---|
| hand-over between two threads, `ArrayBlockingQueue` | 6.4 M messages/s, 8 B/message |
| hand-over between two threads, SPSC ring buffer | **18.7 M messages/s**, 0 B/message |
| encode / decode a 40-byte market-data message | 4.0 ns / 6.6 ns |
| read one field of an encoded message | 1.2 ns |

### Profiling and optimisation

A JFR recording ([docs/PROFILING.md](docs/PROFILING.md)) showed a quarter of the CPU time in the
boxed `HashMap<Long, …>` order index, another large share in `TreeMap` walks for the strategy's
depth queries, and allocation dominated by boxing, per-update lists and execution reports that
nobody read. Six measured changes - reports only for connected traders, an allocation-free level
walk for the strategy, a cached best level, a primitive-keyed open-addressing map, primitive
exchange maps and index loops - raised end-to-end throughput by 28 % (TreeMap) and 46 % (price
ladder), cut allocation per event by 63 % and 68 %, and halved the number of young-generation
collections. The write-up also covers the attempts that did not work: a first hash function that
made the new map slower, and wall-clock A/B runs too noisy to trust.

## Testing

`./gradlew test` runs 301 JUnit 5 tests, among them:

- the order book and matching engine contract suites, run against **both** book implementations
  (exact and partial fills, price and time priority, multi-level sweeps, cancel, modify, duplicate
  ids, negative prices, invalid quantities, empty books);
- a differential fuzz test that compares the two books after every one of 100,000 random operations;
- exchange, risk, position, strategy and inventory tests on a real exchange and feed;
- gateway tests for sequence gaps, stale feeds, buffering and snapshot recovery, and an engine test
  that checks every local book against the exchange after thousands of random message losses;
- determinism: same seed → same checksum, TreeMap = price ladder, replay = original run (also
  through the binary journal), pipeline and 1-64 engine threads = single thread;
- a two-thread test that pushes 10 million messages through the SPSC ring buffer in order.

## Project layout

```
src/main/java/com/gridedge/   the engine (packages above)
src/test/java/com/gridedge/   JUnit 5 tests
src/jmh/java/com/gridedge/    JMH benchmarks and the JOL footprint tool
config/gridedge.jfc           JFR settings used by ./gradlew profile
docs/BENCHMARKS.md            every benchmark run with analysis, raw JSON in docs/results
docs/PROFILING.md             JFR findings before and after the optimisations
scripts/jmh_to_markdown.py    turns JMH JSON results into markdown tables
```

## Limitations and next steps

- Only limit orders; no market, IOC/FOK, iceberg or post-only order types, and no self-trade
  prevention at the exchange (the strategy avoids trading with itself).
- One simulated exchange, no network: the "feed" is a method call, lost messages are simulated.
- The price ladder reserves the whole exchange price range per book; a ladder re-centred around
  the current price would cut its 3.6 MB footprint.
- Messages are still objects on the hot path; a zero-allocation design would pass flyweights over
  pre-allocated buffers (the binary protocol is the first step towards that).
- In partitioned mode a single producer thread generates and routes every event, which limits
  scaling beyond about four engine threads.
