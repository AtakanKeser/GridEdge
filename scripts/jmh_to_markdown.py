#!/usr/bin/env python3
"""Turns a JMH JSON result file into markdown tables.

Usage: python3 scripts/jmh_to_markdown.py build/results/jmh/results.json

The first table shows score, error and allocation per operation (needs -Pprofilers=gc).
The second table shows the latency percentiles of sample-time benchmarks, in nanoseconds.
"""
import json
import sys


def fmt(value):
    if value is None:
        return "-"
    if abs(value) >= 100:
        return f"{value:,.0f}"
    if abs(value) >= 10:
        return f"{value:.1f}"
    return f"{value:.2f}"


def main(path):
    results = json.load(open(path))
    rows = []
    for result in results:
        parts = result["benchmark"].split(".")
        name = f"{parts[-2]}.{parts[-1]}"
        params = ", ".join(f"{k}={v}" for k, v in (result.get("params") or {}).items()) or "-"
        metric = result["primaryMetric"]
        alloc = result.get("secondaryMetrics", {}).get("gc.alloc.rate.norm", {}).get("score")
        rows.append((name, params, result["mode"], metric, alloc))

    print("| Benchmark | Params | Mode | Score | Error | Unit | Alloc (B/op) |")
    print("|---|---|---|---:|---:|---|---:|")
    for name, params, mode, metric, alloc in rows:
        print(f"| {name} | {params} | {mode} | {fmt(metric['score'])} | ±{fmt(metric['scoreError'])} "
              f"| {metric['scoreUnit']} | {fmt(alloc)} |")

    samples = [row for row in rows if row[2] == "sample"]
    if samples:
        print()
        print("| Benchmark | Params | p50 | p90 | p99 | p99.9 | p99.99 | max |")
        print("|---|---|---:|---:|---:|---:|---:|---:|")
        for name, params, _, metric, _ in samples:
            to_ns = 1000.0 if metric["scoreUnit"] == "us/op" else 1.0
            percentiles = metric["scorePercentiles"]
            cells = [f"{percentiles[p] * to_ns:,.0f} ns" for p in ("50.0", "90.0", "99.0", "99.9", "99.99", "100.0")]
            print(f"| {name} | {params} | " + " | ".join(cells) + " |")


if __name__ == "__main__":
    main(sys.argv[1])
