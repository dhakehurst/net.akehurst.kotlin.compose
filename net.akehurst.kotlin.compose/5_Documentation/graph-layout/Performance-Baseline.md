# Layout performance baseline

Recorded by `layout-graph/src/jvmTest/kotlin/test_PerformanceBaseline.kt` (Implementation Plan step 7).
Run it with `./gradlew -PuseMavenLocal=true :layout-graph:jvmTest --tests '*test_PerformanceBaseline*'`; it writes
the same table for the current code to `.gradle-build/layout-graph/performance-baseline.md`. Compare that with the
table below after a change to the layout, and record a new baseline here when the change is intended.

The graphs: 10 packages (containers) holding the classes in turn, each class 160 x 80 dp with 3 edges to random
classes (a fixed random seed), so most edges go between packages. Time is the median of 3 layouts after one
warm-up layout, with a new `CompoundLayoutEngine` each time; memory is what one layout allocates (not what it keeps).

The test fails only when a layout takes far longer than this baseline (10 s for 25 classes up to 80 s for 200),
so that it catches a large slow-down without failing on a slower machine.

## Baseline (2026-12-07, version 2.4.10-SNAPSHOT)

JDK 21, Linux, 4 CPUs (cloud build machine).

| Routing | Packages | Classes | Edges | Median time (s) | Allocated per layout (MB) |
|---|---|---|---|---|---|
| RECTILINEAR | 10 | 25 | 75 | 0.034 | 29 |
| RECTILINEAR | 10 | 50 | 150 | 0.146 | 121 |
| RECTILINEAR | 10 | 100 | 300 | 0.547 | 451 |
| RECTILINEAR | 10 | 200 | 600 | 2.574 | 1891 |
| BUS | 10 | 25 | 75 | 0.020 | 21 |
| BUS | 10 | 50 | 150 | 0.138 | 110 |
| BUS | 10 | 100 | 300 | 0.550 | 398 |
| BUS | 10 | 200 | 600 | 2.448 | 1758 |
