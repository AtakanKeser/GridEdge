# Benchmarks

All numbers on this page are real measurements taken with [JMH](https://github.com/openjdk/jmh)
on the machine below. They are meant to compare designs with each other on the same machine, not
as absolute numbers for other hardware.

| | |
|---|---|
| Machine | Apple M1 Pro, 10 cores (8 performance + 2 efficiency), 16 GB RAM |
| OS | macOS (Darwin 25) |
| JVM | OpenJDK 21.0.12 (Homebrew), default G1 collector, default heap |
| JMH | 1.37, 1 fork, 3 × 1 s warm-up, 5 × 1 s measurement |

Run them yourself:

```bash
./gradlew jmh                                   # everything
./gradlew jmh -Pbenchmarks=OrderBookBenchmark   # one class (regular expression)
./gradlew jmh -Pprofilers=gc                    # add allocation per operation (B/op)
python3 scripts/jmh_to_markdown.py build/results/jmh/results.json
```

Raw JSON results of every run below are kept in [`docs/results`](results).

Notes on reading the numbers:

- **Latency percentiles** come from JMH's sample-time mode. On Apple Silicon `System.nanoTime()`
  ticks in steps of about 41.7 ns, so the lowest percentiles are quantised to multiples of that.
- **Allocation (B/op)** is measured by JMH's GC profiler over the whole iteration. For benchmarks
  with per-invocation setup (`add`, `cancel`, `sweep`) it therefore also includes the objects the
  setup creates (for example the asks that are put back before each sweep).

## 1. First measurements: `TreeMapOrderBook` (step 19)

What is measured:

| Benchmark | What one operation is |
|---|---|
| `MatchingEngineBenchmark.processOrder` | one step of a realistic order flow: a passive or aggressive limit order, or a cancel (book of up to 2,000 orders) |
| `OrderBookBenchmark.add` | adding one order to a book of 10,000 resting orders over 200 price levels |
| `OrderBookBenchmark.cancel` | cancelling one order (random position in its queue) from that book |
| `OrderBookBenchmark.bestBidAndAsk` | reading the best bid and the best ask |
| `MultiLevelMatchingBenchmark.sweep` | one aggressive order that trades with 4 orders on each of `levels` price levels |

Results ([raw](results/01-treemap-baseline.json)):

| Benchmark | Params | Mode | Score | Error | Unit | Alloc (B/op) |
|---|---|---|---:|---:|---|---:|
| MatchingEngineBenchmark.processOrder | - | thrpt | 15.3 | ±0.47 | ops/us | 134 |
| OrderBookBenchmark.add | - | avgt | 29.2 | ±0.87 | ns/op | 160 |
| OrderBookBenchmark.cancel | - | avgt | 13.2 | ±1.63 | ns/op | 184 |
| OrderBookBenchmark.bestBidAndAsk | - | avgt | 7.79 | ±0.18 | ns/op | 0.00 |
| MultiLevelMatchingBenchmark.sweep | levels=1 | avgt | 82.1 | ±5.31 | ns/op | 1,376 |
| MultiLevelMatchingBenchmark.sweep | levels=5 | avgt | 430 | ±19.2 | ns/op | 6,528 |
| MultiLevelMatchingBenchmark.sweep | levels=20 | avgt | 2,033 | ±116 | ns/op | 25,848 |

Latency of a single matching-engine operation:

| Benchmark | p50 | p90 | p99 | p99.9 | p99.99 | max |
|---|---:|---:|---:|---:|---:|---:|
| MatchingEngineBenchmark.processOrder | 83 ns | 167 ns | 292 ns | 3,534 ns | 20,673 ns | 87,808 ns |

Observations:

- The engine handles about **15 million operations per second** on one thread; half of all
  operations finish within 83 ns and 99 % within 292 ns.
- The tail (p99.9 and above) is in the microseconds. At ~1.9 GB/s of allocation the young
  generation fills up often, so GC pauses and TreeMap re-balancing on level creation/removal are
  the prime suspects - to be confirmed with JFR later.
- A sweep costs roughly 20-25 ns per fill, so the matching loop itself is cheap; most of the
  cost of `add` and `cancel` is the `HashMap` index and the `TreeMap` lookup.
- Every operation allocates: new `Order` and `OrderNode` objects, `HashMap` nodes and boxed `Long`
  keys for the order-id index and the price-level map.

## 2. `TreeMapOrderBook` vs `PriceLadderOrderBook` (step 21)

Both implementations pass the same test suites (and a differential fuzz test that compares them
after every operation). Here they run the same benchmarks on two liquidity profiles:

- **DENSE** - neighbouring price levels are 1 tick apart (a liquid contract);
- **SPARSE** - neighbouring price levels are 50 ticks apart (an illiquid contract). When the best
  level empties, the price ladder has to scan the empty slots in between.

### Order book operations

Book with 10,000 resting orders on 200 levels ([raw](results/02-treemap-vs-ladder.json)):

| Operation | TreeMap dense | TreeMap sparse | Ladder dense | Ladder sparse |
|---|---:|---:|---:|---:|
| `add` | 29.1 ns | 30.5 ns | **19.6 ns** | **19.1 ns** |
| `cancel` | 14.5 ns | 13.4 ns | 13.1 ns | 12.5 ns |
| `bestBidAndAsk` | 7.87 ns | 7.90 ns | **0.95 ns** | **0.95 ns** |
| allocation of `add` | 160 B/op | 160 B/op | 136 B/op | 136 B/op |

### Sweeping several price levels

One aggressive order trading with 4 orders on each level:

| Levels | TreeMap dense | TreeMap sparse | Ladder dense | Ladder sparse |
|---:|---:|---:|---:|---:|
| 1 | 80 ns | 84 ns | 81 ns | 72 ns |
| 5 | 476 ns | 471 ns | **421 ns** | 551 ns |
| 20 | 1,906 ns | 2,212 ns | **1,443 ns** | 2,227 ns |

### Matching engine on a realistic flow

Throughput and single-operation latency ([raw](results/02-treemap-vs-ladder-matching-rerun.json),
re-run on an otherwise idle machine):

| Book | Liquidity | Throughput | p50 | p90 | p99 | p99.9 | Alloc |
|---|---|---:|---:|---:|---:|---:|---:|
| TreeMap | dense | 13.0 ± 2.7 ops/µs | 83 ns | 167 ns | 334 ns | 6.5 µs | 134 B/op |
| TreeMap | sparse | 9.6 ± 4.3 ops/µs | 125 ns | 209 ns | 375 ns | 8.6 µs | 172 B/op |
| Ladder | dense | **26.3 ± 2.3 ops/µs** | **41 ns** | **83 ns** | **167 ns** | **2.3 µs** | 105 B/op |
| Ladder | sparse | 11.1 ± 3.6 ops/µs | 42 ns | 250 ns | 1,874 ns | 13.3 µs | 108 B/op |

### Memory footprint

Measured with JOL (`./gradlew footprint`), including the orders themselves:

| Book | Empty book | 10,000 orders on 200 levels | Per order |
|---|---:|---:|---:|
| TreeMap | 184 B | 1,606,680 B | 160 B |
| Price ladder (-€500 … €4,000) | **3,600,144 B** | 5,193,840 B | 159 B on top of the empty book |

### What the numbers say

- **Dense books favour the ladder.** Finding a level is an array index instead of a tree search
  with a boxed `Long` key: the best price is 8× cheaper to read, `add` is a third faster and the
  matching engine does about twice the work per second with half the p99 latency.
- **Sparse books take the advantage away.** Every time the best level empties, the ladder walks
  the empty slots to the next one. Sweeping 20 levels 50 ticks apart costs the same as with the
  TreeMap, throughput is within the noise, and the p99 latency of the ladder is five times worse.
- **The ladder pays in memory.** It reserves one slot per tick for the whole exchange price range:
  3.6 MB per book before the first order, whereas an empty TreeMap book is 184 bytes. The
  simulation keeps two books per instrument (exchange and local copy), i.e. about 115 MB of
  ladders for 16 instruments. A ladder only around the current price (re-centred when the price
  drifts) would cut this, at the cost of more code.
- **Both allocate on every operation** (105-172 B/op): new orders and nodes, and `HashMap`
  entries with boxed `Long` keys for the order-id index. The ladder allocates less because it
  never creates tree entries and keeps empty levels for reuse.
- The error bars of the matching benchmarks are wide. Part of it is the machine: macOS may move
  the benchmark thread between performance and efficiency cores, and a JMH fork allocating
  ~2 GB/s triggers frequent young-generation collections, which show up in the p99.9 tail.

## 3. Thread hand-over: `ArrayBlockingQueue` vs SPSC ring buffer (step 26)

One producer thread offers messages as fast as it can, one consumer thread polls them; both spin
on a full/empty queue. 2 forks ([raw](results/03-queues-and-protocol.json)):

| Queue | Messages per second | Allocation |
|---|---:|---:|
| `ArrayBlockingQueue` (lock + conditions) | 6.5 million | 8.4 B/message |
| `SpscRingBuffer` (release/acquire counters, padded) | **18.9 million** | 0 B/message |

The ring buffer is about **2.9× faster**: no lock is taken, each side writes only its own
counter, and a thread reads the other side's counter only when its cached copy says the queue
is full or empty.

What that means for the whole simulation (1,000,000 market events, three fresh JVMs each, same
checksum `b62a07237cb80329` in every run):

| Mode | Elapsed (3 runs) |
|---|---|
| single thread | 0.91 s, 0.90 s, 0.90 s |
| producer + engine thread, `ArrayBlockingQueue` | 1.00 s, 1.02 s, 1.02 s |
| producer + engine thread, `SpscRingBuffer` | 0.99 s, 0.98 s, 0.98 s |

The faster queue does help (the SPSC pipeline beats the blocking one), but a pipeline is not
faster than a single thread here. Generating a market event costs a small fraction of processing
it, so moving generation to its own thread saves little, while every event now crosses cores:
it is created in one core's cache and read from another's, and the queue itself adds a hand-off.
A pipeline pays off when the stages are balanced; the way to use more cores for this engine is
to split the *processing* - see the partitioning section.

## 4. Binary protocol (step 22)

Encoding into and decoding from a reused buffer ([raw](results/03-queues-and-protocol.json)):

| Operation | Heap buffer | Direct buffer | Allocation |
|---|---:|---:|---:|
| encode market data (40 bytes) | 3.96 ns | 3.81 ns | 0 B |
| decode market data | 6.58 ns | 5.61 ns | 56 B (the event object) |
| encode order entry (48 bytes) | 4.30 ns | - | 0 B |
| read only the sequence number | 1.21 ns | - | 0 B |

Fixed offsets make single-field access almost free: a gateway can check the sequence number of a
message without decoding the rest of it.

## 5. Partitioning instruments over engine threads (step 27)

Every instrument is owned by exactly one engine thread; a single producer thread generates the
market events and routes them through one SPSC ring buffer per engine thread. All runs produce
the same state checksum as the single-threaded run.

5,000,000 market events on 16 instruments (one run each, fresh JVM):

| Mode | Elapsed | Events per second | Speed-up |
|---|---:|---:|---:|
| single thread | 3.18 s | 1.57 million | 1.0× |
| partitioned, 1 engine thread | 3.70 s | 1.35 million | 0.9× |
| partitioned, 2 engine threads | 2.85 s | 1.75 million | 1.1× |
| partitioned, 4 engine threads | 1.45 s | 3.44 million | 2.2× |
| partitioned, 8 engine threads | 1.34 s | 3.74 million | 2.4× |

With one engine thread the queue hand-off only adds cost. From four threads on the engines
work in parallel and the run is more than twice as fast; beyond that the single producer thread,
which generates and routes every event, becomes the limit.

## 6. Hot-path optimisations (step 29)

The JFR profile ([PROFILING.md](PROFILING.md)) pointed at boxing, map lookups and per-update
allocations. Each change below was measured with `TradingEngineBenchmark` - one market event
through the complete engine (exchange, matching, market data, local books, strategy, risk, order
gateway), 3 forks × 5 iterations - before the next one was made. Every step keeps the simulation
checksums unchanged (`b62a07237cb80329` for 1 M events, `f1b17434e5602ee7` for 10 M events).

| # | Change | TreeMap book | alloc | Price ladder | alloc |
|---|---|---:|---:|---:|---:|
| 0 | before step 29 | 1.597 ± 0.113 | 961 B | 2.122 ± 0.162 | 1,036 B |
| 1 | execution reports only for connected traders | 1.641 ± 0.044 | 930 B | 2.156 ± 0.125 | 981 B |
| 2 | strategy walks price levels with `nextPrice` instead of building `BookLevel` lists | **1.974 ± 0.115** | **669 B** | **2.729 ± 0.149** | **616 B** |
| 3 | best level of each `TreeMap` side kept in a field | 1.986 ± 0.152 | 661 B | 2.677 ± 0.227 | 618 B |
| 4 | order-id index in a `LongHashMap` (no `Long` boxing, no map nodes) | 2.064 ± 0.239 | **399 B** | 2.827 ± 0.251 | **442 B** |
| 5 | primitive-keyed session and live-order maps in the exchange | 2.103 ± 0.120 | 397 B | 2.928 ± 0.219 | 345 B |
| 6 | index loops instead of iterators on the per-event path | 2.045 ± 0.123 | 357 B | **3.092 ± 0.236** | 331 B |

Throughput in million market events per second (events/µs), allocation per market event
([raw results](results/engine)).

Overall: **+28 % throughput and -63 % allocation with the TreeMap book, +46 % and -68 % with the
price ladder**. In a 10 M event run the number of young-generation collections fell from 55 to 28
and the total GC pause from 51.7 ms to 29.6 ms.

What did not work, or needed a second attempt:

- **The first `LongHashMap` hashed keys as `key mod capacity`.** Because order ids are
  sequential, they piled up into long runs of occupied slots; every miss and every removal walked
  through them. `OrderBookBenchmark.add` went from 29 ns to 81 ± 85 ns, and the profile showed the
  map's `get` and `closeHole` at 18 % of the CPU. Fibonacci hashing (multiply by 2^64/φ and keep
  the top bits) spreads sequential ids evenly and fixed it.
- **Measuring with whole simulation runs was too coarse.** Five alternating baseline/candidate
  runs of 10 M events could not separate differences below ~3 %: an A/A test (the same build
  against itself) already varied by ±2.5 %. That first comparison even suggested `LongHashMap` was
  3 % slower. The JMH end-to-end benchmark with three forks, whose error bars say how far a number
  can be trusted, showed it was not - and that it removed 40 % of the allocation.
- **Micro-benchmarks can disagree with the whole system.** The best-level cache makes
  `bestBidAndAsk` on the TreeMap book 8× faster (7.74 → 0.95 ns) but is within the noise end to
  end: reading the best level was not the bottleneck any more.

What is left is mostly inherent to the design: every market-data event, order, trade and
execution report is a real object, and the TreeMap book boxes its `Long` price keys - the price
ladder, which indexes an array by price, does not.

## 7. Final results (after step 29)

Every benchmark once more on the optimised code, 2 forks, with the GC profiler
([raw](results/04-final.json)):

| Benchmark | Params | Mode | Score | Error | Unit | Alloc (B/op) |
|---|---|---|---:|---:|---|---:|
| MatchingEngineBenchmark.processOrder | bookType=TREE_MAP, liquidity=DENSE | thrpt | 14.7 | ±4.82 | ops/us | 57.1 |
| MatchingEngineBenchmark.processOrder | bookType=TREE_MAP, liquidity=SPARSE | thrpt | 11.5 | ±1.87 | ops/us | 97.2 |
| MatchingEngineBenchmark.processOrder | bookType=PRICE_LADDER, liquidity=DENSE | thrpt | 23.9 | ±3.32 | ops/us | 42.9 |
| MatchingEngineBenchmark.processOrder | bookType=PRICE_LADDER, liquidity=SPARSE | thrpt | 12.2 | ±1.87 | ops/us | 44.9 |
| QueueBenchmark.transfer | queueType=BLOCKING | thrpt | 12.7 | ±1.19 | ops/us | 8.02 |
| QueueBenchmark.transfer | queueType=SPSC_RING_BUFFER | thrpt | 37.4 | ±3.79 | ops/us | 0.00 |
| TradingEngineBenchmark.processMarketEvent | bookType=TREE_MAP | thrpt | 2.12 | ±0.05 | ops/us | 387 |
| TradingEngineBenchmark.processMarketEvent | bookType=PRICE_LADDER | thrpt | 3.09 | ±0.24 | ops/us | 331 |
| MultiLevelMatchingBenchmark.sweep | bookType=TREE_MAP, levels=1, liquidity=DENSE | avgt | 59.3 | ±2.68 | ns/op | 648 |
| MultiLevelMatchingBenchmark.sweep | bookType=TREE_MAP, levels=1, liquidity=SPARSE | avgt | 57.8 | ±0.54 | ns/op | 648 |
| MultiLevelMatchingBenchmark.sweep | bookType=TREE_MAP, levels=5, liquidity=DENSE | avgt | 334 | ±3.70 | ns/op | 3,080 |
| MultiLevelMatchingBenchmark.sweep | bookType=TREE_MAP, levels=5, liquidity=SPARSE | avgt | 336 | ±5.99 | ns/op | 3,080 |
| MultiLevelMatchingBenchmark.sweep | bookType=TREE_MAP, levels=20, liquidity=DENSE | avgt | 1,301 | ±168 | ns/op | 12,200 |
| MultiLevelMatchingBenchmark.sweep | bookType=TREE_MAP, levels=20, liquidity=SPARSE | avgt | 1,212 | ±29.5 | ns/op | 12,200 |
| MultiLevelMatchingBenchmark.sweep | bookType=PRICE_LADDER, levels=1, liquidity=DENSE | avgt | 55.4 | ±0.97 | ns/op | 448 |
| MultiLevelMatchingBenchmark.sweep | bookType=PRICE_LADDER, levels=1, liquidity=SPARSE | avgt | 55.5 | ±0.39 | ns/op | 448 |
| MultiLevelMatchingBenchmark.sweep | bookType=PRICE_LADDER, levels=5, liquidity=DENSE | avgt | 262 | ±2.56 | ns/op | 1,984 |
| MultiLevelMatchingBenchmark.sweep | bookType=PRICE_LADDER, levels=5, liquidity=SPARSE | avgt | 429 | ±4.55 | ns/op | 1,984 |
| MultiLevelMatchingBenchmark.sweep | bookType=PRICE_LADDER, levels=20, liquidity=DENSE | avgt | 1,055 | ±10.7 | ns/op | 7,744 |
| MultiLevelMatchingBenchmark.sweep | bookType=PRICE_LADDER, levels=20, liquidity=SPARSE | avgt | 1,798 | ±25.7 | ns/op | 7,744 |
| OrderBookBenchmark.add | bookType=TREE_MAP, liquidity=DENSE | avgt | 26.4 | ±1.17 | ns/op | 56.0 |
| OrderBookBenchmark.add | bookType=TREE_MAP, liquidity=SPARSE | avgt | 25.7 | ±0.74 | ns/op | 55.8 |
| OrderBookBenchmark.add | bookType=PRICE_LADDER, liquidity=DENSE | avgt | 23.3 | ±2.32 | ns/op | 32.0 |
| OrderBookBenchmark.add | bookType=PRICE_LADDER, liquidity=SPARSE | avgt | 22.6 | ±1.59 | ns/op | 32.0 |
| OrderBookBenchmark.bestBidAndAsk | bookType=TREE_MAP, liquidity=DENSE | avgt | 0.95 | ±0.04 | ns/op | 0.00 |
| OrderBookBenchmark.bestBidAndAsk | bookType=TREE_MAP, liquidity=SPARSE | avgt | 0.95 | ±0.03 | ns/op | 0.00 |
| OrderBookBenchmark.bestBidAndAsk | bookType=PRICE_LADDER, liquidity=DENSE | avgt | 0.93 | ±0.14 | ns/op | 0.00 |
| OrderBookBenchmark.bestBidAndAsk | bookType=PRICE_LADDER, liquidity=SPARSE | avgt | 0.94 | ±0.07 | ns/op | 0.00 |
| OrderBookBenchmark.cancel | bookType=TREE_MAP, liquidity=DENSE | avgt | 11.1 | ±0.29 | ns/op | 56.0 |
| OrderBookBenchmark.cancel | bookType=TREE_MAP, liquidity=SPARSE | avgt | 11.3 | ±0.41 | ns/op | 55.8 |
| OrderBookBenchmark.cancel | bookType=PRICE_LADDER, liquidity=DENSE | avgt | 9.94 | ±0.29 | ns/op | 32.0 |
| OrderBookBenchmark.cancel | bookType=PRICE_LADDER, liquidity=SPARSE | avgt | 9.96 | ±0.37 | ns/op | 32.0 |
| ProtocolBenchmark.decodeMarketData | - | avgt | 6.58 | ±0.22 | ns/op | 56.0 |
| ProtocolBenchmark.decodeMarketDataDirect | - | avgt | 5.76 | ±0.44 | ns/op | 56.0 |
| ProtocolBenchmark.encodeMarketData | - | avgt | 4.00 | ±0.04 | ns/op | 0.00 |
| ProtocolBenchmark.encodeMarketDataDirect | - | avgt | 3.69 | ±0.03 | ns/op | 0.00 |
| ProtocolBenchmark.encodeOrder | - | avgt | 4.39 | ±0.13 | ns/op | 0.00 |
| ProtocolBenchmark.readSequenceOnly | - | avgt | 1.23 | ±0.01 | ns/op | 0.00 |
| MatchingEngineBenchmark.processOrder | bookType=TREE_MAP, liquidity=DENSE | sample | 0.11 | ±0.10 | us/op | 57.1 |
| MatchingEngineBenchmark.processOrder | bookType=TREE_MAP, liquidity=SPARSE | sample | 0.09 | ±0.01 | us/op | 97.2 |
| MatchingEngineBenchmark.processOrder | bookType=PRICE_LADDER, liquidity=DENSE | sample | 0.07 | ±0.05 | us/op | 42.9 |
| MatchingEngineBenchmark.processOrder | bookType=PRICE_LADDER, liquidity=SPARSE | sample | 0.19 | ±0.06 | us/op | 45.0 |

| Benchmark | Params | p50 | p90 | p99 | p99.9 | p99.99 | max |
|---|---|---:|---:|---:|---:|---:|---:|
| MatchingEngineBenchmark.processOrder | bookType=TREE_MAP, liquidity=DENSE | 41 ns | 42 ns | 167 ns | 8,015 ns | 60,878 ns | 9,551,872 ns |
| MatchingEngineBenchmark.processOrder | bookType=TREE_MAP, liquidity=SPARSE | 42 ns | 166 ns | 250 ns | 4,536 ns | 19,177 ns | 316,416 ns |
| MatchingEngineBenchmark.processOrder | bookType=PRICE_LADDER, liquidity=DENSE | 42 ns | 83 ns | 167 ns | 3,916 ns | 26,943 ns | 3,801,088 ns |
| MatchingEngineBenchmark.processOrder | bookType=PRICE_LADDER, liquidity=SPARSE | 42 ns | 166 ns | 1,500 ns | 9,456 ns | 96,070 ns | 3,342,336 ns |

Compared with the first TreeMap measurements of section 1: `add` 29.2 → 26.4 ns, `cancel`
13.2 → 11.1 ns, best bid/ask 7.79 → 0.95 ns, a 20-level sweep 2,033 → 1,301 ns, and the matching
engine allocates 57 instead of 134 bytes per operation. The median latency of a matching-engine
operation is 41 ns and the p99 167 ns on a dense book, with either implementation.

Simulation of 10,000,000 market events after the optimisations (one run each, fresh JVM,
checksum `f1b17434e5602ee7` in every row):

| Mode | TreeMap book | Price ladder |
|---|---:|---:|
| single thread | 5.67 s | 4.04 s |
| producer + engine thread (SPSC) | - | 4.58 s |
| 2 engine threads | 3.42 s | 2.60 s |
| 4 engine threads | 1.85 s | 2.10 s |
| 8 engine threads | 2.86 s | 2.56 s |

Four engine threads are three times faster than one. With eight, nine busy-spinning threads
compete for 8 performance + 2 efficiency cores, and the single producer thread limits the run.
