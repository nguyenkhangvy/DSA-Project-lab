# Algorithm measurements

Local run, 22 Dec 2026, after merge sort, the FIFO bed queue and BFS were added. Windows, AMD Ryzen 5 7235HS, JDK 17.0.12. Reproduce with scripts/Bench.ps1. No Swing or MySQL in the timed sections. Results are one machine's observations, not universal crossover points.

| Workload | Baseline | Alternative |
|---|---:|---:|
| 100 tickets, enqueue then drain | Sorted array 37 µs | Indexed heap 100 µs |
| 20,000 tickets, enqueue then drain | Sorted array 876,564 µs | Indexed heap 13,534 µs |
| 5 vertices, 7 edges | Dijkstra array 0.09 µs | Dijkstra lazy heap 0.19 µs, adjacency matrix 0.10 µs |
| 3,000 vertices, 9,000 edges | Dijkstra array 30,503.18 µs | Dijkstra lazy heap 2,199.65 µs, adjacency matrix 38,654.33 µs |
| 50,000 synthetic expiry picks | Linear scan 1,077.11 ms | Min heap 27.16 ms |
| 20,000 events, sort | Insertion sort 438.66 ms | Merge sort 5.17 ms |
| 20,000 records, find one by ID | Linear search 4,863.1 ns | Hash table 25.8 ns |

- [Reception](reception.QueueBenchmark.txt) uses five measurements per size after warmup, medians in microseconds. Equal timestamps, deterministic levels, monotonic arrival sequence. The sorted array shifts at insertion then pops the last element. Every output ID is checked against the indexed heap. The array can win at small sizes. Total insertion cost can grow quadratically. The indexed heap supports expected logarithmic changes when hash collisions remain controlled. The display snapshot is separately O(n log n).
- [Routes](network.RouteBenchmark.txt) compares vertex selection strategies on generated connected weighted graphs. The five-node fixture has the same size as the app network, with generated edges. Medians of 15 runs. Sparse graphs favor heap selection at scale. The fixed production graph uses a simple scan. Graph creation is excluded.
- [FEFO](resources.FefoBenchmark.txt) measures building a heap and draining all simulated expiry values versus copying and repeatedly scanning an array. One warmup, then the median of seven rounds with a weighted checksum. The production stock check scans groups and merges matching dates, so do not quote these numbers as a full prescription time.
- [Sorting](dsa.SortBenchmark.txt) and [lookup](dsa.LookupBenchmark.txt) use medians of seven runs and compare the results of both methods. Insertion sort wins at 10 events. Linear search ties with the hash table at 10 records.
- End-to-end app transactions serialize all module state. Wall-clock latency also includes JDBC, rendering and I/O. These benchmarks isolate DSA choices only.
