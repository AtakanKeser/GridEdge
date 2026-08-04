# GridEdge

Low-latency electricity market trading engine and exchange simulator written in Java 21.

GridEdge simulates the core flow of an electronic trading stack for power contracts such as
`DK1-2026-10-01-14:00` (delivery of electricity in the DK1 bidding zone for one hour):

```
Market Data → Order Book → Trading Strategy → Risk Engine → Order Gateway
            → Simulated Exchange → Matching Engine → ACK / FILL / CANCEL
```

> Work in progress. The README will be expanded with the architecture, benchmark results and
> simulation output as the implementation lands.
