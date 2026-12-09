# layout-graph-demo

Compose Desktop demo of the compound graph layout in `layout-graph`. Not published.

## Features

- Scenario picker with fixed scenario IDs: flat and nested graphs, collapsed containers, UML-like and state-like
  diagrams, ports (also on ports), dashed edges, bus routing, node outlines, port labels, fork and join bars,
  edges on edges. The list is in `DemoScenarios.all`; the Implementation Plan's "Scenario corpus" describes each one.
- Ladder diagram scenarios (`LadderDemoScenarios`), drawn with `LadderLayoutView`.
- Live layout using `CompoundGraphLayoutView`.
- Layout preset selector (`DemoLayoutPresets.kt`: the scenario's own layout or one of the presets, and an edge
  routing), and an A/B mode that shows two presets side by side on the same scenario.
- "Re-run layout" button: lays the graph out five times, shows whether the runs are identical and the median
  layout time.
- Debug overlay toggles for rendered bounds and endpoints, ports, edge IDs and content origins.
- Collapse and expand of containers.

## Run

From the `net.akehurst.kotlin.compose/` folder (the Gradle project root):

```sh
./gradlew :layout-graph-demo:run
```

The tests are in `src/commonTest` and `src/jvmTest` (renders, UI tests) and run with `./gradlew :layout-graph-demo:jvmTest`.
