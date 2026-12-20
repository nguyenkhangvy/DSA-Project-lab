# Algorithm measurements

Local run, 20 Dec 2026. Windows, AMD Ryzen 5 7235HS, JDK 17.0.12. Reproduce with scripts/Bench.ps1. No Swing or MySQL in the timed sections. Results are one machine's observations, not universal crossover points.

| Workload | Baseline | Alternative |
|---|---:|---:|
| 100 tickets, enqueue then drain | Sorted array 34 µs | Indexed heap 57 µs |
| 20,000 tickets, enqueue then drain | Sorted array 764,729 µs | Indexed heap 11,551 µs |
| 5 vertices, 7 edges | Dijkstra array 0.22 µs | Dijkstra lazy heap 0.33 µs |
| 3,000 vertices, 9,000 edges | Dijkstra array 19,493.51 µs | Dijkstra lazy heap 1,445.40 µs |
| 50,000 synthetic expiry picks | Linear scan 788.92 ms | Min heap 16.42 ms |

- [Reception](reception.QueueBenchmark.txt) uses five measurements per size after warmup, medians in microseconds. Equal timestamps, deterministic levels, monotonic arrival sequence. The sorted array shifts at insertion then pops the last element. Every output ID is checked against the indexed heap. The array can win at small sizes. Total insertion cost can grow quadratically. The indexed heap supports expected logarithmic changes when hash collisions remain controlled. The display snapshot is separately O(n log n).
- [Routes](network.RouteBenchmark.txt) compares vertex selection strategies on generated connected weighted graphs. The five-node fixture has the same size as the app network, with generated edges. Medians of 15 runs. Sparse graphs favor heap selection at scale. The fixed production graph uses a simple scan. Graph creation is excluded.
- [FEFO](resources.FefoBenchmark.txt) measures building a heap and draining all simulated expiry values versus copying and repeatedly scanning an array. One warmup and one measured round with a weighted checksum. The production stock check scans groups and merges matching dates, so do not quote these numbers as a full prescription time.
- End-to-end app transactions serialize all module state. Wall-clock latency also includes JDBC, rendering and I/O. These benchmarks isolate DSA choices only.
