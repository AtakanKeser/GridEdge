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
