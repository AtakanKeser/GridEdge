# Profiling with Java Flight Recorder

`./gradlew profile` runs a simulation with JFR switched on and writes `build/gridedge.jfr`. The
settings in [`config/gridedge.jfc`](../config/gridedge.jfc) are the JDK's `profile` settings with
three changes: CPU samples every 1 ms instead of every 10 ms, more allocation samples, and every
lock wait recorded (no minimum duration). They were created with:

```bash
jfr configure --input profile --output config/gridedge.jfc \
    jdk.ExecutionSample#period=1ms jdk.ObjectAllocationSample#throttle=1000/s \
    jdk.ThreadPark#threshold=0ms jdk.JavaMonitorEnter#threshold=0ms
```

The recording is analysed with the `jfr` tool of JDK 21:

```bash
./gradlew profile -PprofileArgs="--events 10000000"
jfr view hot-methods build/gridedge.jfr          # where the CPU time goes
jfr view allocation-by-class build/gridedge.jfr  # what is allocated
jfr view allocation-by-site build/gridedge.jfr   # who allocates it
jfr view gc-pauses build/gridedge.jfr            # GC behaviour
jfr view contention-by-site build/gridedge.jfr   # lock contention (monitors)
jfr summary build/gridedge.jfr                   # event counts, e.g. jdk.ThreadPark
```

## Findings (before optimising, step 28)

Single-threaded run, 10,000,000 market events, `TreeMapOrderBook`: 6.79 s
(1.47 million events/s), 4,050 CPU samples.

### CPU hot spots

| Method | Samples | Share |
|---|---:|---:|
| `java.lang.Long.equals(Object)` | 514 | 12.7 % |
| `java.util.HashMap.getNode(Object)` | 498 | 12.3 % |
| `MarketEventGenerator.next()` (the simulated market itself) | 397 | 9.8 % |
| `java.util.TreeMap.computeIfAbsent` | 372 | 9.2 % |
| `java.util.TreeMap.successor` | 321 | 7.9 % |
| `java.util.TreeMap.getEntry` | 304 | 7.5 % |
| `java.util.TreeMap.getFirstEntry` | 190 | 4.7 % |
| `TreeMapOrderBook.add` | 135 | 3.3 % |
| `MarketMakingStrategy.externalBestPrice` | 86 | 2.1 % |
| `SimulatedExchange$InstrumentState.onOrderCanceled` | 76 | 1.9 % |

- **A quarter of the CPU time is the order-id index.** `HashMap<Long, OrderNode>` hashes a boxed
  `Long`, walks a bucket and calls `Long.equals` on every lookup, and there are several lookups per
  event (exchange book, local book, cancels, fills).
- **Another 30 % is `TreeMap` work**: finding/creating price levels, reading the first entry for
  the best price, and walking the tree with `successor` - mostly for the strategy, which asks for
  the top price levels after every book update.

### Allocation

| Class | Share | | Allocation site | Share |
|---|---:|---|---|---:|
| `java.lang.Long` | 22.6 % | | `Long.valueOf` | 22.6 % |
| `ExecutionReport` | 12.9 % | | `MarketDataPublisher.publish` | 11.2 % |
| `MarketDataEvent` | 11.2 % | | `ArrayList.grow` | 10.4 % |
| `Object[]` | 10.4 % | | `TreeMapOrderBook.levels` | 10.2 % |
| `BookLevel` | 10.1 % | | `ExecutionReport.ack` | 8.9 % |
| `Order` | 5.0 % | | `HashMap.newNode` | 4.0 % |
| `HashMap$Node` | 4.0 % | | `TreeMap.exportEntry` | 3.6 % |
| `AbstractMap$SimpleImmutableEntry` | 3.6 % | | `ClientOrderKey.of` | 2.6 % |

- **Boxing is the biggest allocator**: every order id and price used as a map key becomes a
  `Long` (only -128…127 are cached).
- **The strategy's depth query allocates on every book update**: `levels()` builds an `ArrayList`
  of `BookLevel` records (`ArrayList.grow`, `BookLevel`, together ~20 %).
- **Execution reports are built for traders nobody listens to**: the exchange creates an
  `ExecutionReport` for every order of every simulated participant and then drops it because only
  our trader is connected (~13 %).
- `TreeMap.firstEntry()` returns a fresh `SimpleImmutableEntry` each time the best order is read.
- Market-data events, orders and trades are real messages of the system and are expected.

### GC

55 young collections in 6.8 s, no old-generation collection. The young generation (~189 MB)
shrinks to ~4.9 MB at every collection: almost every object dies young, which is exactly what
G1 handles well. Pauses: median 0.77 ms, p99 1.73 ms, 51.7 ms in total (0.8 % of the run). These
pauses are what shows up as the p99.9 tail of the matching benchmark.

### Lock contention

| Run | `jdk.ThreadPark` | `jdk.JavaMonitorEnter` |
|---|---:|---:|
| single thread, 10 M events | 0 | 1 (JFR's own periodic task) |
| pipeline with `ArrayBlockingQueue`, 5 M events | **430,077** | 3 |
| partitioned, 4 engine threads, SPSC ring buffers, 5 M events | **0** | 113 (class loading at start-up) |

- The engine itself takes no locks, as intended by the single-writer design.
- `ArrayBlockingQueue` parks a thread on its `Condition` whenever the queue is empty or full:
  430 thousand parks (most shorter than 2 µs, some up to 25 ms) in a 4.4 s run. Every park and
  wake-up is a trip through the OS scheduler.
- The SPSC ring buffers never park (they spin). The only monitors seen in the partitioned run
  are class-loader locks while four engine threads start up at the same moment.

## What to optimise (step 29)

1. Replace the `HashMap<Long, OrderNode>` order index with a primitive `long`-keyed hash map:
   no boxing, no `Long.equals`, no `HashMap$Node` per order.
2. Give the strategy an allocation-free way to walk price levels instead of `levels()`.
3. Only build execution reports for traders that are connected.
4. Remember the best price level in `TreeMapOrderBook` instead of calling `firstEntry()`.

Each change is measured with the benchmarks before the next one (see
[BENCHMARKS.md](BENCHMARKS.md), section 6).

## After the optimisations

Same run (10,000,000 events, TreeMap book) after step 29:

| | Before | After |
|---|---:|---:|
| young-generation collections | 55 | 28 |
| total GC pause | 51.7 ms | 29.6 ms |
| allocation per market event (JMH, end to end) | 961 B | 357 B |

The biggest allocation sites now are the messages themselves (`MarketDataEvent`, `Order`,
`OrderNode`, `Trade`, `ExecutionReport` for our own trader) and the boxed `Long` price keys of the
TreeMap book; the order-id index, the strategy's depth queries, unread execution reports and
iterator objects no longer allocate.
