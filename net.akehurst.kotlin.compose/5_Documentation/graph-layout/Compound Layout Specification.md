# Compound Graph Layout Specification

## Implementation tracking

Implementation steps and review checkpoints are tracked in:
- `5_Documentation/graph-layout/Compound Layout Implementation Plan.md`

## Checklist
- [x] Capture the current layout limitations
- [x] Summarize the research-driven layout goals
- [x] Specify the compound/recursive layout architecture
- [x] Define routing, ports, and container behavior
- [x] Record implementation phases and open questions

## 1. Purpose

The current layout implementation is a flat Sugiyama-style graph layout. It is adequate for simple graphs, but it does not handle compound graphs well and produces weak results for UML-like diagrams with nested packages, nested statecharts, containment regions, or edges that cross hierarchy boundaries.

This document defines a better layout plan based on:

- `A New Approach for Visualizing UML Class Diagrams`
- `Automatic Layout and Structure-Based Editing of UML Diagrams`
- Sugiyama-style layered layout ideas
- compound/layout concepts similar to yFiles hierarchical and series-parallel layouts

## 2. Design Goals

### Primary goals
- Support graphs nested inside other graphs.
- Support different child-layout strategies per container.
- Each container may optionally specify the layout used for its immediate children.
- If a container does not specify a child layout, it inherits the effective child layout from its parent.
- The child layout is an algorithm passed in by the caller (a `ChildLayoutAlgorithm`), not a value chosen from an enum. Callers can supply their own.
- The default child layout for most diagrams is `SugiyamaChildLayout.DEFAULT`.
- Provide at least these built-in child layout algorithms:
  - `SugiyamaChildLayout` for general graph-style (layered) layout
  - `TessellateChildLayout` for deterministic tiling layouts, for example state regions
- Layout multiple packages, regions, or statecharts cleanly.
- For region-based containers, tile regions to fill available content area (top-to-bottom, left-to-right) with no unused gaps.
- Render region separators as single shared divider lines (no double-stroked adjacent borders).
- Keep hierarchies visually consistent and readable.
- Improve crossing minimization and orthogonal routing.
- Preserve clear separation between containment and ordinary adjacency edges.
- Keep the core algorithm domain-agnostic (no UML/statechart/package-specific behavior in core steps).
- Support collapsing/expanding contained graphs with configurable default visibility.

### Secondary goals
- Keep the implementation deterministic.
- Keep layout output consistent across supported Compose targets for identical input.
- Preserve the Compose rendering model.
- Make the layout extensible for diagram-specific presets.

## 3. Research-driven layout principles

The cited papers are inspiration sources for constraints and techniques. They do **not** define domain-specific hard-coding in the algorithm. The implementation must remain generic and only consume abstract graph semantics.

### From the UML class-diagram paper
Use these ideas:
- mixed hierarchical + non-hierarchical graph handling
- uniform direction within each hierarchy
- avoidance of hierarchy nesting
- orthogonal routing
- merged/clean inheritance rendering
- planarization with dummy vertices for crossings
- cluster-aware processing to keep hierarchies separated

### From the compound-graph paper
Use these ideas:
- model the diagram as a compound graph
- maintain an inclusion tree for nested structures
- recurse from inner graphs to outer graphs
- treat cross-hierarchy edges explicitly
- support diagrams where edges connect different hierarchy levels

### From Sugiyama / yFiles-style layout concepts
Use these ideas:
- layered assignment
- crossing reduction by barycenter/median heuristics
- dummy nodes for long edges
- port-aware routing
- hierarchical layout as a preset
- series-parallel handling for tree-like subregions where useful

## 4. Problems in the original implementation

This section records why the compound layout was written. It describes the flat layout as it was before the compound
engine (`CompoundLayoutEngine`, `CompoundGraphLayoutView`) replaced it; the flat view in `GraphLayout.kt` is deprecated
since 2.4.10. `SugiyamaLayout` is still used, per graph level, by `SugiyamaChildLayout`.

The original flat use of `layout-graph/src/commonMain/kotlin/SugiyamaLayout.kt`:
- assumes a single flat graph
- has no representation for containment or child graphs
- treats all edges as ordinary adjacency edges
- cannot compute bounds for nested packages or regions
- has no recursive layout step
- routes edges without respecting container boundaries
- cannot make nested diagrams visually compact or stable

The flat `layout-graph/src/commonMain/kotlin/GraphLayout.kt` rendering code also assumed a flat coordinate space.

## 5. Proposed architecture

### 5.1 Graph model
Introduce a compound graph model with:
- nodes
- child graphs / nested regions
- inclusion relationships
- adjacency edges
- edge semantics, such as:
  - hierarchy / inheritance
  - ordinary association
  - self-loop
  - cross-boundary edge

Containment/inclusion is structural data (parent-child ownership), not a routable edge type.

### 5.2 Recursive layout pipeline
For each graph level:
1. Layout child graphs first.
2. Compute each child’s bounding box.
3. Treat each child graph as an atomic compound node in the parent graph.
4. Run layered layout on the parent level.
5. Place children inside parent containers.
6. Route edges that enter/leave containers through boundary ports.

### 5.3 Layout strategy per level
Each local graph level should use a Sugiyama-style pipeline:
- cycle removal
- layer assignment
- dummy node insertion
- crossing reduction
- coordinate assignment
- edge routing

But all steps must be compound-aware.

### 5.4 Proposed Kotlin model changes

The model as implemented (2.4.10). Comments name the sections that describe each field.

```kotlin
data class GraphLayoutCompoundGraphState(
    val id: String,
    val routing: EdgeRouting = EdgeRouting.RECTILINEAR,
    val root: GraphLayoutCompoundGraph = GraphLayoutCompoundGraph("root")
)

class GraphLayoutCompoundGraph(
    val id: String,
    val childLayout: ChildLayoutAlgorithm? = null,
    nodes: Map<String, GraphLayoutCompoundNode> = emptyMap(),     // copied
    edges: Map<String, GraphLayoutCompoundEdge> = emptyMap(),     // copied
    children: Map<String, GraphLayoutCompoundGraph> = emptyMap(), // copied
    isCollapsed: Boolean = false
) {
    val nodes: MutableMap<String, GraphLayoutCompoundNode>     // observed by Compose, insertion order
    val edges: MutableMap<String, GraphLayoutCompoundEdge>     // observed by Compose, insertion order
    val children: MutableMap<String, GraphLayoutCompoundGraph> // observed by Compose, insertion order
    var isCollapsed: Boolean                                   // Compose state
}

data class GraphLayoutCompoundNode(
    val id: String,
    val widthHint: Double? = null,                     // dp, minimum
    val heightHint: Double? = null,                    // dp, minimum
    val containerPaddingHint: PaddingHint? = null,     // dp, extra size: left + right added to the width, top + bottom to the height
    val ports: List<GraphLayoutCompoundPort> = emptyList(), // §7.6
    val outline: NodeOutline = NodeOutline.Rectangle,  // §7.6
    val incomingSides: Set<FlowSide>? = null,          // §7.7
    val outgoingSides: Set<FlowSide>? = null,          // §7.7
    val hintsFollowFlow: Boolean = false               // §7.7
) {
    val metadata: MutableMap<String, String>           // not read by the layout
}
```

**Position and size contract for nodes:**

- **Position (`x`, `y`) is never caller-supplied.** It is always the exclusive output of the layout algorithm. Callers must not provide positional fields when constructing `GraphLayoutCompoundNode`.
- **Leaf node size** is resolved in this order of precedence:
  1. `widthHint`/`heightHint` if provided — first-pass fixed size.
  2. `CompoundLayoutConfig.defaultNodeWidth` / `defaultNodeHeight` — when no hint is provided.
  3. Compose-measured size — triggers an automatic re-layout pass once the node composable is measured (see §5.9.1).
- **Container node size** is computed from child bounds inflated by Compose-measured child-host insets (`ContainerChildHostMetrics`). The container's own content is measured like a leaf's (what it draws, not counting its children; the children host has no intrinsic size), with `widthHint`/`heightHint` as minimums: `size = max(measuredContent ?: hint ?: defaultSize, hint, childContentSize + measuredInsets)`. A collapsed container is therefore as large as what it draws, and an expanded one is at least that size.
- `widthHint` and `heightHint` are always optional. Callers that omit them receive the engine default on the first layout pass.

```kotlin
data class GraphLayoutCompoundEdge(
    val id: String,
    val sourceId: String,       // a node, a port, or another edge (§7.8)
    val targetId: String,
    val busGroup: String? = null,  // §7.1, EdgeRouting.BUS
    val sourceAlong: Double = 0.5, // where on the edge named by sourceId, when it names one (§7.8)
    val targetAlong: Double = 0.5
) {
    val metadata: MutableMap<String, String>           // not read by the layout
}
```

### 5.5 Proposed enums

The enums proposed here (`CompoundGraphKind`, `NodeKind`, `EdgeKind`, `CollapsePolicy`) and the `kind`, `collapsePolicy`
and `routeBoundary` fields were removed in 2.4.10: the engine never read them (`routeBoundary` stopped having an effect
when boundary-point routing was removed). A node is a container when a child graph has its id; a self-loop is an edge
whose source and target are the same; the collapsed state is `isCollapsed`.

### 5.5.1 Child layout algorithm

The layout of one graph level's direct children is pluggable:

```kotlin
fun interface ChildLayoutAlgorithm {
    fun layout(input: ChildLayoutInput): ChildLayoutResult
    val layerDirection: LayerDirection get() = LayerDirection.TOP_DOWN // the flow of the level, for FlowSide (§7.7)
}

data class ChildLayoutEdge(val id: String, val sourceId: String, val targetId: String)

data class ChildLayoutInput(
    val graphId: String,
    val nodes: List<GraphLayoutCompoundNode>,
    val nodeSizesById: Map<String, GraphSize>,
    val edges: List<ChildLayoutEdge>,         // already projected onto this level's nodes
    val horizontalPullById: Map<String, Double> = emptyMap(),     // < 0 pulls a node left, > 0 right (§7.6); may be ignored
    val previousBoundsById: Map<String, CompoundRect> = emptyMap(), // where nodes were in the layout this one replaces (§5.9, stableRelayout); may be ignored
    val edgeAttachments: List<ChildLayoutEdgeAttachment> = emptyList() // edges on edges of this level, not in edges (§7.8); may be ignored
)

data class ChildLayoutEdgeAttachment(val edgeId: String, val nodeId: String, val hostEdgeId: String, val along: Double = 0.5)

data class ChildLayoutResult(
    val nodeSizesById: Map<String, GraphSize>,   // may differ from the input sizes
    val nodeTopLeftById: Map<String, GraphPoint>, // local coordinates
    val edgeRoutesByEdgeId: Map<String, List<GraphPoint>>, // missing edges are routed by the engine
    val contentWidth: Double,
    val contentHeight: Double,
    val busHintsByNodeId: Map<String, BusHint> = emptyMap() // shape of a node's bus, for EdgeRouting.BUS
)
```

Built-in implementations:

- `SugiyamaChildLayout(layerSpacing, nodeSpacing, edgeRouting, direction)`, where `direction` is `LayerDirection.TOP_DOWN` (default) or `LEFT_RIGHT` (layers are columns), with the presets `DEFAULT`, `HIERARCHY_BIASED`, `ORTHOGONAL_BIASED`, `COMPACT` and `CHANNEL_BIASED` in its companion object. These presets replace the former `CompoundLayoutProfile` enum.
- `TessellateChildLayout`, which tiles the children and ignores edges.
- `TreeChildLayout(parentEnd, trunkSide, ...)`, an indented tree: each node's children are placed one per row below it, shifted right, like a file explorer. `parentEnd` says which end of an edge is the parent: `TARGET` (default, as UML generalisation) or `SOURCE`. `trunkSide` is `SIDE` (trunk leaves the parent's right side into a bus beside the children) or `BOTTOM` (trunk runs straight down from the parent's bottom and the branches leave it sideways). It sets bus hints for `EdgeRouting.BUS`. A node with several parents goes under the first (by edge id).

The engine-wide default is `CompoundLayoutConfig.defaultChildLayout`.

Rendering concerns stay outside the core layout model. Compose-specific content is mapped in the rendering layer using stable node/edge IDs.

Container presentation geometry (child-content origin, header reservation, and content insets) is also outside the core model. The core `GraphLayoutCompoundGraph` must not carry explicit fields such as `childContentOffsetX`, `childContentOffsetY`, `padding`, or `headerHeight`; these are derived by the Compose renderer and provided to layout as measured container metrics. The one exception is `GraphLayoutCompoundNode.containerPaddingHint`, an optional extra size a caller can add to a node on top of what is measured.

### 5.6 Proposed layout result shape

The layout result should return stable IDs and both local/global coordinates.

```kotlin
data class CompoundLayoutResult(
    val graphId: String,
    val localBounds: CompoundRect,
    val globalBounds: CompoundRect,
    val localNodePositions: Map<String, GraphPoint>,
    val globalNodePositions: Map<String, GraphPoint>,
    val childResults: Map<String, CompoundLayoutResult>,
    val nodeLayoutsById: Map<String, CompoundNodeLayout>,     // every visible node and port: local and global position, size
    val graphLayoutsById: Map<String, CompoundGraphLayout>,   // every visible graph level: offsets, content size, child layout used
    val edgeRoutesByEdgeId: Map<String, List<GraphPoint>>,    // global coordinates
    val edgeEndpointsByEdgeId: Map<String, Pair<String, String>>, // the visible nodes each edge is drawn between (source to target)
    val edgeEndAnchorsByEdgeId: Map<String, EdgeEndAnchors>,  // ends restricted by incomingSides/outgoingSides (§7.7)
    val edgeBuses: List<EdgeBus>,                             // EdgeRouting.BUS (§7.1)
    val portLabelBoundsById: Map<String, CompoundRect>,       // port labels (§7.6)
    val edgeEndsOnEdgesByEdgeId: Map<String, EdgeEndsOnEdges> // ends of edges on other edges (§7.8)
)
```

All values are in dp (§13, Q7). `CompoundRect` holds `left`, `top`, `right` and `bottom`.

This keeps the result API independent of a specific internal algorithm type and allows rendering without recomputing layout.

### 5.6.1 Child-layout selection contract

- Each container may declare `childLayout` to control how its immediate children are arranged.
- If `childLayout == null`, the container inherits the effective child layout from its parent.
- The root graph defaults to `CompoundLayoutConfig.defaultChildLayout` (`SugiyamaChildLayout.DEFAULT`) unless explicitly configured otherwise.
- `SugiyamaChildLayout` uses the standard graph-oriented (layered) local pipeline.
- `TessellateChildLayout` uses deterministic tiling for the container's immediate children and is intended for structures such as state regions.
- Any other `ChildLayoutAlgorithm` implementation, including a lambda, can be used in the same way.
- Child-layout selection applies only to direct children of that container; nested containers resolve their own effective child layout independently.

### 5.7 Coordinate and transform contract

- Each graph level computes positions in local coordinates relative to its own `(0,0)`.
- Parent placement defines a translation transform for each child graph.
- Global coordinates are derived by accumulating ancestor transforms.
- `edgeRoutesByEdgeId` is in global coordinates for direct rendering.
- Container rendering order is parent background -> child content -> edges/labels.

### 5.8 Domain-agnostic semantic inputs

The core algorithm should only consume abstract semantics:

- containment relation (inclusion tree)
- directed-priority edges (preferred flow direction)
- undirected/general adjacency edges
- boundary-crossing permissions
- routing constraints (bend penalty, crossing penalty, orthogonality preference)

Domain concepts (UML/statechart/package) must be mapped to these generic semantics outside the core layout engine.

### 5.9 Compose content and the UI/algorithm boundary

The layout *algorithm* is UI-agnostic: `GraphLayoutCompoundNode`, `GraphLayoutCompoundEdge`, and `GraphLayoutCompoundGraph` carry no Compose dependencies and can be used in any context.

The *caller-facing state class* `GraphLayoutCompoundGraphState` is the integration point for Compose UIs. It holds:

- `nodeContentById: Map<String, @Composable (@Composable () -> Unit) -> Unit>` — Compose content for each node, keyed by stable node ID. The lambda receives a `children` composable so container-like nodes can render their nested content within their own visual chrome, while leaf nodes may ignore it.
- `edgeContentById: Map<String, GraphLayoutEdgeContent>` — structured rendering information for each edge, keyed by stable edge ID.

Minimum caller-facing edge-rendering shape:

```kotlin
enum class EdgeContentPosition {
    START,
    MIDDLE,
    END
}

data class GraphLayoutEdgeSymbol(
    val pathPoints: List<Offset>,
    val isClosed: Boolean = true,
    val fillColor: Color = Color.Transparent,
    val strokeColor: Color = Color(0xFF444444),
    val strokeWidth: Float = 1.5f
)

data class GraphLayoutEdgeText(
    val position: EdgeContentPosition = EdgeContentPosition.MIDDLE,
    val id: String? = null,         // keeps remembered state with this text among texts at the same position; null: the text itself
                                    // (equals: same position and content lambda); give an id when texts are made inside a composable
    val content: @Composable () -> Unit
)

data class GraphLayoutEdgeContent(
    val startSymbol: GraphLayoutEdgeSymbol? = null,
    val endSymbol: GraphLayoutEdgeSymbol? = null,
    val texts: List<GraphLayoutEdgeText> = emptyList(),
    val lineColor: Color? = null,   // null: CompoundGraphLayoutColors.edgeLine of the view
    val lineWidth: Float = 2f,      // dp
    val lineDash: List<Float>? = null // dp, on, off, ...; null is a solid line
)
```

View options of `CompoundGraphLayoutView` (all default to the earlier look and behaviour):

- `colors: CompoundGraphLayoutColors` — the colours the view draws itself: default edge line colour,
  the edge highlight (`edgeHighlight`: while the pointer is over an edge's label, a halo 6 dp wider than the line
  under that edge and behind its labels; `Color.Transparent` turns it off), missing-content placeholders (`error`,
  `errorBackground`), tessellation dividers, and the debug and content-origin overlays. Pass colours from the app theme to match light and dark themes.
- `initialView: InitialViewPlacement` — `AS_GIVEN` (default: the view state is left as passed in),
  `CENTRE` (zoom 1, centred), or `FIT_AND_CENTRE` (zoomed out so the graph fits, never zoomed in beyond 1,
  and not below `minZoom`, then centred). The view calls `updateView` with the placement
  until the user pans or zooms.
  The drawing the view places, centres and fits holds the nodes, the edge routes, the port labels and the edge labels
  as placed: an edge label wider than the nodes it sits between (a chain of narrow nodes in one column) makes the
  drawing wider, so it is not cut off at the drawing's side. Edge labels are placed after the layout is drawn, so a new
  layout (and each frame of a transition) keeps the room the labels placed before needed until its own are placed;
  the drawing does not jump on a relayout when the labels need the same room.
- `options.avoidLabelOverlap: Boolean = true` — an edge label on its line that would overlap an earlier edge label, a
  node, a container header, a bend of its own edge or another edge's line slides along its own edge to the nearest
  place where it overlaps none of these, at most a quarter of the edge's length away. Where there is none, the other edges' lines are given up first (it stays where
  it was if that is otherwise free); on an edge too short for that it may sit beside the line instead. A bend is given
  up next, then the nodes; a label that still finds no place stays where it was. Labels that do not overlap are not moved. A label
  beside its line moves as described under `endLabelPlacement`. A label of an edge held by an expanded container (the
  end that holds the other, else the innermost container holding both ends) does not leave that container's child
  area (`CompoundLayoutResult.edgeAreaByEdgeId`): leaving it counts as overlapping a node. The layout keeps room for
  `MIDDLE` labels on their line (see 7.4) but not for the other edges' lines, so in a tight layout a moved label can
  still cover part of another edge's line.
- `options.endLabelPlacement: EdgeLabelPlacement = BESIDE_LINE` (since 2.4.10) — where `START` and `END` labels go.
  `BESIDE_LINE` puts each beside its line near its end, as UML draws association end texts (role names, multiplicities):
  the label starts a small gap (4 dp) along the line from the end, keeps half the end symbol's width plus 3 dp
  from the line (close to its own line, so it reads as that line's label), and goes above a horizontal line or right of a vertical one, else on the other side, else further out
  or further along, wherever it crosses no edge segment (its own included), node or earlier label, and no other edge's
  line passes between it and its own line (so it is not read as that line's label). When the ends on a node side are
  too close for that, `endLabelWithoutRoom` decides. With `RECTILINEAR` routing the view passes the measured label
  sizes to the layout (`CompoundLayoutEngine.layout(edgeEndLabelSizesById = ...)`), which makes room for them between
  the ends on a node side (see 7.4). `ON_LINE` keeps the earlier placement: on the line, 18 dp from the end.
- `options.endLabelWithoutRoom: EdgeLabelWithoutRoom = OVERLAP_EDGES` (since 2.4.10) — what a `START` or `END` label
  beside its line does when no place near its end is free: `OVERLAP_EDGES` keeps it beside its line by its end (at
  most one 4 dp step along), where it may cover other edges' lines but not nodes or other labels; `SLIDE_ALONG` moves
  it along its line, away from its end, to the first place where it overlaps nothing.
- `options.middleLabelPlacement: EdgeLabelPlacement = ON_LINE` (since 2.4.10) — where `MIDDLE` labels go: on the line
  at its middle (sliding with `avoidLabelOverlap`), or `BESIDE_LINE`, beside the middle by the same rules as end labels.
  With `ON_LINE` the view passes the measured sizes of the `MIDDLE` labels (not those of self loops, which go beside
  the loop) to the layout (`CompoundLayoutEngine.layout(edgeMiddleLabelSizesById = ...)`), which keeps room for them
  (see 7.4). No room is kept for `BESIDE_LINE` middle labels.
- `options.directEdgeEndGap: Dp = 2.dp` — for `EdgeRouting.DIRECT`, the gap between each edge end and the drawn node border.

Since 2.4.10:

- The layout runs off the UI thread (`Dispatchers.Default`). The input is copied first, so the caller can change
  the graph meanwhile; a layout superseded by newer measurements or a change to the graph is cancelled.
- The graph model is observed (since 2.4.10): `nodes`, `edges` and `children` of every `GraphLayoutCompoundGraph`
  and its `isCollapsed` are Compose snapshot state, so the view lays the graph out again by itself after any
  change, for example `toggleCollapsed` or adding a node. The maps keep insertion order, so the layout does not
  depend on how keys hash. Change the graph on the UI thread. The `layoutKey` parameter was removed.
  `layingOutPlaceholder: @Composable () -> Unit` is shown, centred, until the first layout of a state id is ready;
  later layouts keep the previous one on screen. While a layout is computed or a transition runs, the view carries
  the test tag `CompoundGraphLayoutViewTags.LAYING_OUT`.
- `options.focusNodeId: String? = null` — when a new layout replaces the one shown, this node keeps its screen position:
  the view changes the offset (not the zoom) and calls `updateView` with it, instead of applying `initialView`.
- `options.relayoutAnimationMillis: Int = 0` — animated transition to a new layout of the same state id: nodes move and
  resize, new nodes fade in growing out of their container or a connected node, removed nodes and edges fade out,
  edge ends stay on the drawn node borders. The transition waits (up to 1 s) for new nodes to be measured. Clicks
  are ignored while it runs. 0 switches at once.
- `options.stableRelayout: Boolean = false` — a new layout of the same state id starts from the one shown
  (`CompoundLayoutEngine.layout(previous = ...)`, `ChildLayoutInput.previousBoundsById`): for layered layouts nodes
  keep their layer where the edges allow and their order in a layer unless a full crossing reduction finds fewer
  crossings. The layout then depends on what was shown before.
- `layoutErrorContent: @Composable (Throwable) -> Unit` and `onLayoutError: (Throwable) -> Unit` — when a layout
  throws (for example an invalid graph, see `validateInvariants`), the error content is shown instead of the graph
  (default: the message in `CompoundGraphLayoutColors.error`), with test tag
  `CompoundGraphLayoutViewTags.LAYOUT_ERROR`, and the callback is called. The graph comes back when a later layout
  succeeds. Before 2.4.10 the exception ended the composition.
- `options.minZoom: Float? = null`, `options.maxZoom: Float = 5f` — the zoom range of pinch and scroll-wheel zoom, also used by
  `FIT_AND_CENTRE`. Null `minZoom` is the zoom at which the whole graph fits, or 0.5 for a graph smaller than that,
  so a large graph can always be zoomed out to be seen whole. (Before 2.4.10 the range was fixed at 0.5 to 5.)
  `LadderLayoutView` has the same two parameters.
- `options.lineCrossings: LineCrossingStyle = NONE`, `options.lineCrossingSize: Dp = 4.dp` — marks where two edge
  lines cross without joining, so a crossing is not mistaken for a junction: `ARC` (a small semicircle) or `V` (a
  small V) of one line over the other, `lineCrossingSize` wide either side of the crossing and as high. The more
  horizontal line hops (with `DIRECT` routing, the flatter one; for equally steep lines, the edge drawn later). Only
  real crossings get a hop: not lines that end on another line (bus branches, edges ending on edges), touch it at a
  bend or lie on top of it (a shared bus line); nor a hop that would not fit on its segment or would come within
  the end symbol's length of the route's end. Hops on one segment with less than three quarters of `lineCrossingSize` of
  straight line between them merge into one flat-topped hop. Hops are part of the line, so dashes and the label-hover highlight follow them. They are computed from the
  drawn routes once per layout (again on each frame of a relayout transition), not on pan or zoom.
- `options.junctionDots: Boolean = false` — with `BUS` routing, a dot (twice the line width in radius, in the
  line colour of the bus's first edge) at each point where the lines of a bus really join: a bend of a bus route
  from which lines go out in three or more directions.
- Scroll-wheel zoom consumes the scroll event, so a scrolling parent does not scroll as well.
- The options marked `options.` above are fields of one parameter, `options: CompoundGraphLayoutOptions`
  (a data class; all fields have defaults), instead of separate parameters. Before 2.4.10 `avoidLabelOverlap`
  and `directEdgeEndGap` were parameters of the view: pass `options = CompoundGraphLayoutOptions(avoidLabelOverlap = false)`.
- Points and sizes in the layout API are `GraphPoint(x, y)` and `GraphSize(width, height)` (data classes, Double)
  instead of `Pair<Double, Double>`: edge routes, node positions, `ChildLayoutInput`/`ChildLayoutResult`,
  `CompoundLayoutEngine.layout(leafSizesByNodeId = ...)`, `SugiyamaLayoutData` and the ladder rung points.
  Destructuring (`val (x, y) = point`) still works.

This mirrors the pattern of the earlier flat-state API while extending it so both node visuals and edge visuals are externally supplied and remain stable across recomputations. The algorithm receives only `root: GraphLayoutCompoundGraph`; the renderer looks up node composables and edge rendering entries by the same stable IDs present in the layout result and applies them to the computed node bounds and edge routes. This keeps the boundary clean without preventing the library from being used as a Compose layout engine.

### 5.9.1 Compose-measured container metrics contract

- Child placement origin is defined by where a container composable places its `children` host in Compose, not by explicit model fields.
- Container inflation for child content is derived from measured Compose geometry (left/top/right/bottom insets between the container node bounds and the child host bounds).
- The layout flow may use a deterministic fallback inset on the first pass, then automatically re-run once measured insets are available.
- For identical measured metrics and graph input, output remains deterministic.
- This integration path is Compose-only; no platform-agnostic metric provider is required in this phase.

Edge rendering contract:
- the layout result remains responsible for geometry only (`edgeRoutesByEdgeId` and endpoint positions)
- edge rendering metadata is resolved separately via `edgeContentById`
- edge content must be attachable by stable edge ID so routing can change without losing the associated visual decorators
- endpoint symbols are defined by local path points and attached to the start/end route tangents
- text labels declare whether they appear at the `START`, `MIDDLE`, or `END` of the route
- an edge with no registered content still renders with the default route stroke

## 6. Compound-graph behavior

### 6.1 Containers
A container/package/statechart region should:
- have its own bounds
- allow the Compose layer to decide whether a distinct visual boundary is rendered
- optionally have a header area if the Compose presentation requires one

Container visuals are not part of the core layout contract:

- a container does not need to have a distinct visual boundary, although many diagram styles will choose to render one
- visualization is provided by the Compose-specific rendering layer
- child-content origin and insets are determined by Compose measurement of the container's child host
- these measurements are supplied to layout as container metrics; they are not stored as explicit fields in the core compound graph model

Container content contract: `CompoundGraphLayoutView` wraps every node's content, and the `children` host it gives a container's content, in a box that fills the bounds the layout gave the node (`fillMaxSize`). So the drawn container always covers the area the layout reserved for it and its children, even when the content itself would be smaller. Container content should fill the area it is given too; it may also set a minimum size of its own, which the layout then measures.

### 6.2 Child graphs
A child graph should:
- be laid out in its own local coordinate system
- be positioned relative to its parent container
- contribute to the parent container’s size

### 6.3 Region-based layout contract

When a container's effective `childLayout` is `TessellateChildLayout`, the local level should use tessellated placement semantics:

- children are arranged as a deterministic row-major tiling (`left->right`, then `top->bottom`)
- tiles fill the full available content area inside the container as defined by measured child-host bounds
- any visual header/padding/margin treatment remains Compose-facing and influences layout only through measured container metrics
- region child bounds are normalized to tile bounds before parent-level placement to avoid residual gaps from author-provided hints
- divider rendering is single-pass at shared boundaries; adjacent regions must not each paint their own border on the same seam

`TessellateChildLayout` is typically used for region-like children, but it remains a generic layout option rather than a UML/statechart-specific rule.

This keeps region diagrams visually stable and prevents "double wall" artifacts.

### 6.4 Collapse/expand behavior

Containers must support two states:
- expanded: children and internal edges are visible and laid out normally
- collapsed: container is represented as a single summary node

Rules:
- the state, initial and at runtime, is held in `isCollapsed`
- collapsed containers do not render internal nodes/edges
- collapsed containers still participate in parent layout as atomic nodes
- edges from/to hidden descendants are rerouted to the collapsed container boundary
- expanding a container restores child layout with stable relative ordering where possible
- optionally, the container's node content can show what it holds, from `containerSummary(containerNodeId)`
  (see §13, Q6); the view does not draw a summary itself

### 6.5 Cross-container edges
Edges between nodes in different containers should:
- attach to boundary ports
- avoid passing through unrelated containers
- use dummy points if needed
- preserve readability over compactness when those conflict

### 6.6 Containment semantics
Containment must be explicit and acyclic.

- Every node belongs to exactly one direct parent graph.
- Child graphs may contain nodes and subgraphs recursively.
- Inclusion relationships define structure, not ordinary graph connectivity.
- Layout must never infer containment from adjacency edges alone.
- Containment is represented by parent-child ownership, not by edges.

## 7. Routing and ports

### 7.1 Routing modes
- `DIRECT`
- `RECTILINEAR`
- compound-aware rectilinear routing
- `BUS`: rectilinear, but edges that meet a node on the same side share one trunk and a bus line, with a branch to each of their other ends (as UML generalisation trees). See below.

`BUS` routing (`BusEdgeRouter`, set on `GraphLayoutCompoundGraphState.routing`):
- Edges merge at a node when they leave it through the same side, whatever their direction, when they have the same `GraphLayoutCompoundEdge.busGroup` (null is a group too), and when their symbols at that node are the same.
- An edge joins a bus at one end only: the end with the bigger group; ties go to the target end. A group needs at least two edges, unless a bus hint allows one.
- The bus lies midway between the shared node and the nearest node on its branches. Buses that share that gap and overlap along it are spread evenly across the part of the gap they share (if it is too narrow, `busSpacing` apart), unless that would take one into a node. Lines into the same side of a node are spread along it.
- When several sides would do, the side with the most edges wins, then the target end, then the widest gap.
- The symbol at the shared node is drawn once, by the first edge of the bus (`CompoundLayoutResult.edgeBuses`).
- Edges whose trunk, bus or branch would cross another node (including the node at the end of another branch of the same bus), self loops, port edges, and edges between a container and its contents are routed as `RECTILINEAR`.
- Those edges keep clear of the buses: running along a trunk, bus or branch costs as much as running along a container's border band, and an end does not meet a node side within `edgeSpacing` (and half of both end symbols plus `endSymbolGap`) of where a bus line meets it. When a bus line takes the middle of the side facing the other end, the edge ends at the nearest clear place on that side, and starts straight across from it when the other end faces that side.
- Not supported: one connector joining many nodes (a hyperedge); an edge in buses at both ends.

Endpoint boundary attachment contract:
- All routed edges terminate at node/container boundaries, never at visual centers.
- For `DIRECT`, compute each endpoint as the intersection of the straight center-to-center ray with the source/target boundary.
- For `RECTILINEAR` (including compound-aware rectilinear), choose boundary touch points that reduce overlap and ambiguity; default to the center of the closest border side when no stronger separation heuristic applies.

### 7.2 Port rules
- ordinary nodes use node-side ports
- containers use boundary ports
- port side should depend on edge direction and layer placement
- multi-edges should be separated instead of stacked on top of each other
- collapsed containers must expose boundary ports for all external connectivity represented by hidden descendants
- endpoint anchor selection should prefer distinct boundary positions for parallel/near-parallel routes to improve readability

Region routing refinement:
- (historical) region containers used to opt out of boundary routing with `routeBoundary = false`. Boundary points are no longer added (§13, Q2), so the option was removed in 2.4.10.

### 7.3 Edge handling rules
- self-loops should be local and readable. A self loop (source and target the same node) is a small rectangular loop out of one side of its node and back, with all routings: on a side that has no other node within the loop, then the side that the fewest other routes pass through (not counting edges of the node itself), then the one with the fewest other edge ends (on ties right, left, bottom, top). Several loops on a node nest, each `edgeSpacing` further out. A self loop's MIDDLE label goes beside the loop, whatever `middleLabelPlacement` says. A self loop of a node hidden in a collapsed container is hidden too.
- `RECTILINEAR` and `BUS`: two edges that leave (or enter) a node at the same point, run together and then turn opposite ways, leave through the sides they turn towards instead, when the node side is small (shorter than four router margins, for example a decision diamond) or the edge's other end lies wholly beyond the side it turns towards (any size of node). The new route is searched for near the old one and taken when it costs at most one bend more and crosses no more edges; as a safety bound for large diagrams, a search that needs more than ten times the work of the edge's first search (and more than 1000 search steps) keeps the old route. Ends with a fixed side (side rules, ports) keep it; with `BUS`, a split end keeps clear of the buses on its new side.
- long edges should use dummy nodes
- internal edges should stay inside the container if possible
- external edges should leave and enter via container boundaries
- edges may be rerouted around a container if that reduces crossings or bends

### 7.4 Deterministic endpoint geometry notes

To keep endpoint clipping deterministic across JVM/JS/Wasm, use the following rules:

- **Boundary epsilon**: use a fixed epsilon (`1e-6`) for boundary membership/intersection checks.
- **Shape model**: nodes and containers are laid out and routed around as axis-aligned rectangles (their bounding boxes). Edge ends are then clipped to the node's `outline` (§7.6), which is the bounding box for the default `NodeOutline.Rectangle`.
- **Direct endpoint rule**: for edge `u -> v`, compute the center-to-center ray and clip at the first boundary hit from each side.
- **Degenerate direct case**: if source and target centers are equal, choose anchor side by deterministic priority `RIGHT, BOTTOM, LEFT, TOP`.
- **Corner hits**: if intersection lies within epsilon of a corner, resolve to a single side by deterministic priority `RIGHT, BOTTOM, LEFT, TOP`.
- **Rectilinear default anchor**: choose the closest border side center to the first/last orthogonal segment direction.
- **Rectilinear ties**: if equal distance/score, break ties by side priority `RIGHT, BOTTOM, LEFT, TOP`, then by stable node ID.
- **Parallel-edge separation**: apply deterministic slot offsets indexed by stable edge ID ordering to avoid stacked endpoints.

`RECTILINEAR` spacing of shared segments and edge ends (`OrthogonalEdgeRouter`, since 2.4.10):
- Segments of different edges that lie on one line and overlap are spread `edgeSpacing` (8 dp) apart around the line. They are ordered so that the edges do not cross where they turn off the line: an edge that turns to the left (or up) goes on that side, the sooner it turns the further out; then by edge id.
- Spreading never moves a segment, or the segments it joins, into a node (an obstacle of the edge, or its own source or target), off its end node, or out of the container it is routed in. The group is then shifted along the line, one `edgeSpacing` at a time, to the nearest place where nothing enters a node; for a group of up to 5 edges, other orders are tried next. Where nothing works, only the segments that can move do.
- Edge ends with an end symbol that share a side of a node are at least half of each symbol's width (across the edge, stroke included) plus `endSymbolGap` (4 dp) apart, and at least `edgeSpacing`; pairs of ends without symbols keep their spacing. The ends move as little as possible along the side, in their order, and stay on it (the first and last symbol stay on the side where there is room); an end whose move would take its route into a node, or along another edge's route, stays where it is. A straight route moves at both ends, so the sides are spread again (a few passes at most) until no end moves. The engine passes the symbol widths from `GraphLayoutEdgeContent.startSymbol`/`endSymbol`, and `CompoundLayoutResult.edgeEndAnchorsByEdgeId` gives where anchored ends finally are.
- Edge ends with a label beside their line (`edgeEndLabelSizesById`) get room for it. The label goes right of a vertical line and above a horizontal one, so on a top or bottom side it sits between its end and the next end along, and on a left or right side between its end and the one before. That pair of ends is then at least 3 dp (the label's gap to its own line) + the label's size across the line + 12 dp (four times as much to the next line, so the label reads as its own line's) + half of each end symbol's width apart. The label of the first or last end on a side goes outside the ends (the view's label placement tries the other side when the first one is not free), so it needs no room. Ends stay on the side, at least half of `edgeSpacing` (or half a symbol) from its corners; where the side is too short they are spread as far as it allows, and `endLabelWithoutRoom` decides what the label does. The labels are measured after the first layout, so a graph shown for the first time is laid out a second time with their sizes, and its edge ends can move once.
- An edge with a `MIDDLE` label on its line (`edgeMiddleLabelSizesById`) gets room for it on one of its segments: a piece of the segment as long as the label (along the line) where the label, centred on the line, keeps 2 dp from every node (other than the containers holding the edge) and stays inside the child area of the container holding the edge (`edgeAreaByEdgeId`). Where no segment has that room after spreading, a segment between two bends is moved across to the nearest place where it has, if the route then keeps out of the nodes as spreading does and runs along no other route closer than `edgeSpacing`. Where there is still no room, the engine makes the container larger and lays out again (up to 3 passes, as for ports on curved outlines): wider by twice the label's overhang (the children stay centred, so the line moves in by the overhang), or taller at the bottom. Where nodes (or segments too short for the label) leave it no room even ignoring the container, the next pass lays out the graph level holding the edge, and the levels between it and the edge's ends, with a node gap (`ChildLayoutInput.minimumGap`) at least as wide as the label's larger side plus 2 dp each side; tessellated levels keep their touching cells. A label held back by the top of the child area gets no room. The growth is checked for every routing (`DIRECT` and `BUS` too; on a slanted `DIRECT` segment the label is tried every 2 dp along it); only the segment move is `RECTILINEAR`-only. Each growth pass is a whole layout again, so a diagram with many labelled edges in tight containers can take up to about half as long again. As with end labels, the labels are measured after the first layout, so a graph shown for the first time is laid out a second time with their sizes.
- A route with an end symbol runs straight from that end for at least the symbol's length (along the edge, stroke included) plus `endSymbolGap` before it bends, so the symbol sits on a straight piece; the route search does not bend closer, and spreading does not shorten that segment below it (or below what it was). An edge between nested nodes (container to child) is not held to this.
- After all edges are routed, each edge whose route crosses another edge's route is routed again with `crossingCost` (default 2 × `bendCost`, 80 dp of length) added for each crossing, for example to arrive on another side of its target. The new route is taken only when it crosses fewer routes and stays inside the box around all nodes and the old route, so avoiding a crossing never takes an edge round the outside of the diagram. To keep large layouts fast, only edges with one or two crossings are routed again, only route segments near the edge are charged, and a search that needs more than twice the work of the edge's first search keeps the old route. `crossingCost = 0` turns this off.
- **Output normalization**: snap values with absolute magnitude `< epsilon` to `0.0` to reduce floating-point drift in snapshots.

### 7.5 Routing preferences by `SugiyamaChildLayout` preset

- `DEFAULT`: balanced crossing and bend minimization.
- `HIERARCHY_BIASED`: stronger directional alignment and layer stability.
- `ORTHOGONAL_BIASED`: stronger bend/right-angle constraints.
- `COMPACT`: smaller area with acceptable crossing increase.
- `CHANNEL_BIASED`: straighter parallel channels for near series-parallel graphs.

### 7.6 Ports (nodes on the border of their owner)

A node owns its ports: nodes placed on its border, for example UML/SysML ports, action pins or state entry/exit points. This is generic: a port can have any content and size, and the owner can be a leaf or a container. Set `GraphLayoutCompoundNode.ports = listOf(GraphLayoutCompoundPort(id, side, placement))` and register the port's content with `addNodeContent(portId)` like any node.

- Port ids share the node id space, so edges connect to ports like any node. A port cannot contain nodes.
- **Ports on ports** (for example SysML v2 nested ports): a port can have its own `ports`, placed on its border by the same rules. The outer port grows to fit them, and its owner keeps room for the parts that stick out. A free port on a port is not put on the side facing into the owner; it can be pinned to any side. The outer port's side takes the edges of its own ports into account.
- **Shapes**: a node or port can have an `outline` (`NodeOutline`): `Rectangle` (the default, its bounding box), `RoundedRectangle(cornerRadius)` (dp), `Ellipse` (a circle in a square box), or `Polygon(points)` with points as fractions of the box (`Polygon.DIAMOND` for a decision node). Edge ends stop at the outline (moved along their end segment, or along the line between centres for `DIRECT`), and ports sit on it: where the port is along its side, a straddling port is centred on the outline and an inside or outside port touches it. The layout still sizes and spaces nodes by their bounding boxes. The content draws the node, so it should draw the same shape.
- **Labels**: a port can have a label, for example its name, registered with `addPortLabelContent(portId)`. The engine takes the measured label sizes (`CompoundLayoutEngine.layout(portLabelSizesById = ...)`) and returns where each label is (`CompoundLayoutResult.portLabelBoundsById`); `CompoundGraphLayoutView` measures and draws them. A label sits beside its port along the owner's border, touching the border, outside the owner by default or inside it (`GraphLayoutCompoundPort.labelPlacement`, set per port). It goes on the side of the port that fewer of the port's edges head to (counted from where the nodes at their other ends are), away from an end of the port that has ports of its own, and after the port (right or below) on a tie. The layout keeps room for it: along the side, and outside the owner (or, for an inside label of a container, inside it, so the children keep clear). An inside label of a leaf can cover the leaf's content; `LocalNodePortReach` includes inside labels, so the content can keep clear of them. The edge routers treat labels as obstacles, so `RECTILINEAR` and `BUS` edges go around them; the gaps beside a label leave the edges of its port, and of the next port, free to leave straight. `DIRECT` edges can still cross labels.
- **Visible outside and inside**: edges may connect a port to nodes outside its owner and to the owner's children. A port stays on its owner when the owner is collapsed.
- **Side**: when `side` is null the layout chooses it, facing the nodes the port is connected to (inside or outside, on average, relative to the owner's shape). A caller can pin a side.
- **Placement**: `STRADDLE` (default) centres the port on the border line; `INSIDE` and `OUTSIDE` put it just inside or just outside, touching the border.
- **Position along the side**: chosen by the layout, as close as possible to the connected nodes, in that order, without overlaps. On a container, left and right ports stay below the header, and on any node ports keep off the parts of a side its keep-out boxes block (see **Header**).
- **Room**: the owner grows so each side fits its ports; the layout keeps room around the owner for the part that sticks out, and a container keeps its children clear of the part that reaches in, with a channel for edges.
- **Header**: two ways keep ports off what node content draws at its border, such as a header or a frame's name tab.
  - **Keep-out boxes**: content marks an element with `Modifier.portKeepOut()`. `CompoundGraphLayoutView` measures the element's box in the node and passes it to the engine (`CompoundLayoutEngine.layout(portKeepOutsById = ...)`, rectangles in dp from the node's top left). Where a box comes nearer to a side than the ports on that side reach in (plus a gap), that part of the side is blocked: the ports there, pinned to the side or not, keep their side and go along it past the blocked part, to the nearer free part, keeping their order; the node grows when the rest of the side is too short for them. A box that covers a whole side, or leaves too little room at both ends of it for even the shortest port there plus its gaps (for example a header that fills the node's width with a small inset), does not block that side: the ports must go somewhere. The node grows only for the part of a box within its own measured size (not grown for its ports), because the boxes are measured in the node as last laid out and a box whose size follows the node's would otherwise grow it on every layout. The view also stops such a box from starting layouts for ever: new boxes of a node are not taken when they were measured in a layout that only new keep-out boxes started and that changed the node's size. So mark only what must stay clear and keeps its size when the node grows, such as the tab or the name text. A node can mark several elements; a port's content can mark them for the port's own ports.
  - **Port reach**: `CompoundGraphLayoutView` gives each node's content `LocalNodePortReach`: how far the node's ports reach inside it from each side, in dp, for chosen and pinned sides alike. Content can keep its header clear of top ports by starting it `LocalNodePortReach.current.top` below its top border (the demo's container content does this). Do not use both for the same element: a keep-out box that moves with the ports would move them again.
- **Layout outside**: for ordering, an edge to a port counts as an edge to its owner.
- **Layout inside**: a child connected to a port on the left side is placed at the left of its layer, and at the right for a right-side port (`ChildLayoutInput.horizontalPullById`; `SugiyamaChildLayout` uses it). In the same way, a child connected directly to a node outside its container is pulled towards the side of the container where that node was in the first pass, so edges into the container cross less.
- **Ports facing each other**: a port whose only edge goes to another port aims at that port. When that port also has only this edge, both aim at the point midway between them, so the two ports line up where their owners leave room. The ports are placed again for this a few times; their sides, their order along a side and the sides of their labels stay as first chosen.
- The layout runs twice when the graph has ports or an edge into a container: the first pass chooses the free sides and shows where the nodes are, the second makes room for the ports and orders the children by it.
- **Routing**: an edge leaves a port straight out through its side, or straight in when the other end is the owner or inside it. An edge between two nodes in the same container stays inside that container.

The layout never adds boundary points to containers on its own (§13, Q2): a diagram that needs them uses explicit ports.

### 7.7 Edge end sides (fork and join bars, decisions)

A node can limit which sides of its border edge ends attach to: `GraphLayoutCompoundNode.incomingSides` for the ends of edges whose target is the node, `outgoingSides` for edges whose source is the node. Null (the default) allows any side, as before. For example a UML/SysML fork bar sets `incomingSides = setOf(FlowSide.UPSTREAM)` and `outgoingSides = setOf(FlowSide.DOWNSTREAM)`.

- **Sides are relative to the flow** of the graph level the node is in (`ChildLayoutAlgorithm.layerDirection`; `SugiyamaChildLayout` returns its `direction`, other layouts count as `TOP_DOWN`). `FlowSide.toBorderSide(direction)`:

  | FlowSide | TOP_DOWN | LEFT_RIGHT |
  |---|---|---|
  | UPSTREAM | TOP | LEFT |
  | DOWNSTREAM | BOTTOM | RIGHT |
  | LEFT_OF_FLOW | LEFT | TOP |
  | RIGHT_OF_FLOW | RIGHT | BOTTOM |

  LEFT_RIGHT is TOP_DOWN with x and y swapped, so the sides across the flow keep the order of the nodes in a layer.
- **Choosing a side**: of the allowed sides that the node at the other end is in front of, an end takes the one with the fewest ends so far (ends with fewer such sides choose first; on a tie, the side the other end is furthest in front of). When the other end is in front of none, the end takes the side it is least behind.
- **Spreading**: the ends on one side (incoming and outgoing together) are spread evenly along it, ordered by where their other ends are along that side, never merged into one point. An end whose other end's centre line is within half a slot spacing moves onto that line, so its edge needs no jog, as long as it stays in order and at least the router's edge spacing away from its neighbours, bus points and the side's ends. On a node with an `outline`, the points are on the outline.
- **Routing**: `RECTILINEAR` edges leave and arrive at a right angle to the side. `DIRECT` edges go straight from the attach point; when the other end lies behind the side, the edge first leaves the side at a right angle for a short stub (the router margin), then goes round the nearer end of the side (and past the far side when needed), so it does not cross the node. With `BUS`, a restricted node can still get a bus, but only on one of its allowed sides, and a branch only arrives at a restricted node on an allowed side; ends not on a bus are spread between the bus points.
- **Not restricted**: self loops, edges between a container and a node inside it, and edges to the node's ports.
- **Result**: `CompoundLayoutResult.edgeEndAnchorsByEdgeId` gives the point and side of each restricted end. `CompoundGraphLayoutView` keeps these ends where the layout put them (it does not clip them again to the drawn node).
- **Content**: `LocalLayerDirection` gives node content the direction of its graph level, so a bar can draw itself across the flow and be measured at that size. Alternatively `hintsFollowFlow = true` takes `widthHint` and `heightHint` as given for TOP_DOWN and swaps them on a LEFT_RIGHT level.
- Edges that do not touch such a node keep their routes. With `DIRECT` and `BUS` they are exactly as before; with `RECTILINEAR` the router spaces parallel segments of all edges together, so an unrelated edge keeps its path but can move by a lane where it runs next to an edge whose end moved. The demo scenarios `fork_join_top_down` and `fork_join_left_right` show it.

### 7.8 Edges on edges (comments, association classes, constraints)

An end of an edge may name another edge instead of a node or port: `GraphLayoutCompoundEdge(id = "e2", sourceId = "C", targetId = "e1")`. Uses (UML 2.5.1): a comment or constraint anchored to a relationship, for example the condition of an «extend» (18.1.4); the dashed line from an association class to its association (11.5.4); a constraint such as {xor} between two associations (7.7.4), an edge whose ends are both edges.

- **Where it attaches**: on the route of the named edge, at `sourceAlong` / `targetAlong` of its length (0 its source end, 1 its target end; 0.5, the midpoint by path length, by default). The fraction is ignored for an end on a node or port.
- **Order**: ordinary edges are routed first, then the edges on edges, each after the edges it ends on. An edge may end on another edge on an edge, at any depth.
- **Validation** (`validateInvariants`, reported like a missing node id): an end that names nothing; an edge that ends on itself; a fraction outside 0..1; edges that end on each other in a cycle; an end naming an id that is both a node or port and an edge, or an edge id used more than once.
- **Placement** (`SugiyamaChildLayout`, when the edge on an edge and the edge it ends on are in the same graph level, and its other end is a node of that level): the edge it ends on spans at least two layers, and the node at the other end (the comment or association class) goes in a layer between its ends, next to that edge's bend point there, closer to it than the node spacing (`nodeSpacing * nodeClearance`). That bend point is at the middle of the layer, level with the node, so the edge on the edge is short and, for `DIRECT`, straight across. The diagram may get a layer taller. Other child layouts get the pairs in `ChildLayoutInput.edgeAttachments` and may ignore them. When the layering cannot do it without a cycle, the node is laid out as usual.
- **Routing**: `DIRECT` edges on edges are straight, from the node's border (or the point on the other edge) to the point on the edge. With `RECTILINEAR` and `BUS`, the edge router routes them around the nodes, leaving the edge they end on at a right angle; an end on a node leaves the side facing the point, level with it where the side allows. Edges on edges never share a bus. Limits: they are routed one at a time, so they are not spaced apart from the segments of other edges and can run along one; and the edge they end on is routed by the router, not along the layer placement, so the point can be off the layer of the node beside it (the edge on the edge then bends).
- **Collapsed containers**: when the edge an end names is hidden inside a collapsed container, the end goes to that container, as an edge to a hidden node does.
- **Result**: `CompoundLayoutResult.edgeEndsOnEdgesByEdgeId` gives, for each end on an edge, the edge, the fraction and the point. In `edgeEndpointsByEdgeId` such an end has the id of the edge it is on. `CompoundGraphLayoutView` draws the end on the edge on that edge as drawn (with `DIRECT` the view moves the ends of edges to the drawn nodes, so the point is found again along the drawn route), with no `directEdgeEndGap` there, and clips an end at a node to the drawn node as usual. During an animated relayout the end stays on the drawn edge; a new edge on an edge fades in at its route rather than growing from the line between its ends.
- **Drawing**: `GraphLayoutEdgeContent` is unchanged; a dashed line (`lineDash`) with no symbols is the usual case. Labels work as on any edge, but the layout keeps no room for them.
- The demo scenario `edges_on_edges` shows an association class, a comment and an {xor} constraint.

## 8. Layout quality criteria

The result should make it easy to see:
- which nodes belong to which package or region
- which edges are internal vs external
- which hierarchy direction is being followed
- which containers are nested inside others
- where cross-hierarchy interactions happen

The layout should reduce:
- edge crossings
- unnecessary bends
- hierarchy nesting confusion
- edge routes passing through unrelated boxes

When collapse state changes, the layout should preserve:
- stable positioning of unaffected regions
- deterministic rerouting for external edges
- minimal visual jump for nearby nodes where possible

## 9. Implementation phases

### Phase 0: Contracts and compatibility
- define input/output contracts (semantic model, internal model, render result)
- document coordinate/transform guarantees and ID stability
- add adapter from flat API to compound API for incremental migration

### Phase 1: Model refactor
- add compound graph structures
- represent nested graphs and boundary metadata
- classify edge semantics

### Phase 2: Recursive layout engine
- layout leaves first
- compute container bounds
- build parent-level layouts from child bounds

### Phase 3: Compound-aware Sugiyama
- adapt layer assignment and crossing reduction
- preserve hierarchy direction
- keep child graphs atomic at parent levels

### Phase 4: Routing
- boundary port routing
- orthogonal routes around containers
- clearer multi-edge and self-loop handling

### Phase 5: Rendering
- update Compose rendering for nested graphs
- render containers before children
- draw edge routes in global coordinates

### Phase 6: Refinement
- add presets for UML class diagrams, packages, and statecharts
- tune spacing and alignment
- validate against representative diagrams

### Phase 7: Determinism and performance hardening
- enforce stable tie-breakers in every ordering step (ID-based)
- add incremental recompute boundaries for collapse/expand changes
- track baseline performance and memory budgets on representative graphs

## 10. Suggested algorithm outline

1. Build a compound graph from the semantic model.
2. Validate the inclusion tree.
3. Resolve the collapse state of each container (`isCollapsed`).
4. Resolve the effective `childLayout` for each container by inheriting from the parent when unspecified.
5. Identify visible leaf graphs under the current collapse configuration.
6. Layout visible leaves by calling the effective `childLayout` algorithm.
   - `SugiyamaChildLayout` -> graph-oriented local layout pipeline
   - `TessellateChildLayout` -> deterministic tiling of immediate children
7. Compute child bounds and inflate by Compose-measured container metrics (child-host origin/insets) where applicable.
8. Replace each child graph with an atomic compound node in the parent graph.
9. For collapsed children, aggregate descendant external connections into container boundary ports.
10. Run the selected parent-level layout for the container's immediate children.
11. Route edges that cross graph boundaries using boundary ports.
12. Lift child coordinates into the parent coordinate system.
13. Merge all local results into one global result.

## 11. Proposed testing strategy

### Structural tests
- empty graph
- single node
- one container with two children
- two sibling containers with cross edges
- deeply nested container tree
- cyclic adjacency graph with acyclic containment tree
- collapsed container with descendants
- mixed collapsed and expanded siblings

### Visual/layout tests
- UML class diagram with inheritance and associations
- package tree with cross-package dependencies
- statechart with nested composite states
- mixed diagram with both local and cross-boundary edges

### Assertions
- child bounds are inside parent bounds
- no node is placed outside its container
- tessellated region children fill the container content area without internal gaps (except configured header area)
- region separators render as single lines on shared seams (no doubled adjacent borders)
- cross-boundary edges attach to boundary ports
- all edge endpoints lie on source/target boundaries (within epsilon), not node centers
- direct-routing endpoints match center-ray-to-boundary intersections
- rectilinear-routing endpoints use suitable boundary sides and default to closest-border centers when ties/constraints do not dictate otherwise
- containment tree remains acyclic
- layout output is deterministic for identical input
- layout output is identical across supported targets (JVM/JS/Wasm) for identical input
- collapsed container hides all descendants from rendering output
- collapsed/expanded state follows `isCollapsed`
- expanding then collapsing preserves deterministic external edge routing
- edge routes are keyed by stable edge IDs (`edgeRoutesByEdgeId`)

### Platform coverage
- run deterministic layout assertions in `commonTest`
- run cross-target parity snapshots in `jvmTest` and JS/Wasm test targets

## 12. Suggested generic presets

- `genericCompound`
- `hierarchyBiased`
- `orthogonalBiased`
- `compact`
- `treeLikeSeriesParallel`

These are algorithmic profiles, not domain profiles. The implemented ones are the `SugiyamaChildLayout` presets (see §5.5.1). Because each container sets its own `childLayout`, a diagram may use `SugiyamaChildLayout.HIERARCHY_BIASED` overall while a specific container uses `TessellateChildLayout` for its immediate children.

## 13. Open questions

1. Should containers be explicit graph objects or inferred from input data?
   **Answer:** explicit, as now (a container is a node with its own child graph).
2. Should cross-boundary edges always use boundary ports?
   **Answer:** no, and there is no option to turn them on. Diagrams that need them (for example SysML internal block diagrams) use explicit ports (§7.6).
3. Should profile selection be static or auto-selected from graph metrics?
   **Answer:** static: the caller chooses a `ChildLayoutAlgorithm` per container. An "auto" algorithm may be added later as an optional choice.
4. Should orthogonal readability always win over compactness?
   **Answer:** yes. Orthogonal (`RECTILINEAR`) routing is the default, and nodes are spread out for clean routes, unless the caller fixes the size (not supported yet: width and height hints are minimums). Leaf sizes come from the measured Compose content.
5. How should first-pass fallback insets be tuned before Compose measurements are available?
   **Answer:** left to the implementation (defaults in `CompoundLayoutConfig`).
6. Should collapsed containers show summary metadata (for example, descendant count, edge count)?
   **Answer:** optionally (2026-12-07). The view draws nothing by itself. `containerSummary(containerNodeId)` on
   the graph state gives a `ContainerSummary` (nodes inside at every depth, edges inside, edges crossing the
   border), which the container's own node content can show, typically while collapsed.
7. Should layout spacing scale with screen density?
   **Answer:** yes (2026-11-04). The layout works in dp, and the views convert to and from pixels. See `Density-Scaling.md`.

## 14. Recommended first implementation scope

To reduce risk, implement in this order:

1. Add compound graph data structures and a flat-API adapter without breaking existing callers.
2. Implement recursive leaf-first layout for nested containers.
3. Keep the existing Sugiyama implementation for individual levels.
4. Add boundary-port routing for edges that cross containers, keyed by edge ID.
5. Update `GraphLayoutView` to consume recursive layout results. (Done as a new view, `CompoundGraphLayoutView`; the flat `GraphLayoutView` is deprecated since 2.4.10.)
6. Add tests for nested compound graphs and cross-boundary edge cases before optimizing aesthetics.

## 15. Acceptance criteria

The layout is successful if it can:
- lay out nested compound graphs cleanly
- keep children inside their containers
- route cross-container edges clearly
- preserve hierarchy direction consistency
- reduce crossings compared with the current implementation
- remain stable as the graph changes incrementally
- support both default-expanded and default-collapsed containers
- support runtime toggle between collapsed and expanded states
- return deterministic edge routes keyed by stable edge IDs
- produce the same layout output on supported platforms for identical inputs

Additionally, the same core algorithm implementation must work unchanged across at least two different domain mappings (for example, class-like graphs and state-like graphs) by changing only input mapping/profile configuration.

## 16. Notes for future iteration

This specification is intentionally implementation-oriented, so it can be refined into a concrete design doc or directly converted into code tasks. If needed, the next iteration can break this into:
- API changes
- data model changes
- algorithm changes
- rendering changes
- test scenarios

