# Changes

## 2.4.10 (not released yet)

### layout-graph

New
- Faster layout of large graphs: Sugiyama crossing reduction uses local swaps and an O(E log V) crossing count,
  and the orthogonal edge router uses A* (a 200-class diagram went from over 5 minutes to about 3.4 s).
- `CompoundGraphLayoutView` lays out off the UI thread and keeps the previous layout on screen meanwhile.
  New parameter `layingOutPlaceholder`, shown until the first layout is ready; test tag
  `CompoundGraphLayoutViewTags.LAYING_OUT` while laying out.
- `focusNodeId`: a node that keeps its screen position when a new layout replaces the one shown.
- `relayoutAnimationMillis` (default 0): animated transition between layouts.
- `stableRelayout` (default false): a new layout starts from the one shown (layers and order kept where possible);
  engine `CompoundLayoutEngine.layout(previous = ...)` and `ChildLayoutInput.previousBoundsById`.
- `layoutErrorContent` and `onLayoutError`: a failed layout (for example an invalid graph) is shown in the view and
  reported, instead of crashing the app; test tag `CompoundGraphLayoutViewTags.LAYOUT_ERROR`.
- `minZoom` and `maxZoom` on `CompoundGraphLayoutView` and `LadderLayoutView`. By default the user can zoom out until
  the whole graph fits (or to 0.5 for a smaller graph), and in to 5. `FIT_AND_CENTRE` uses the same minimum, so a
  large graph now fits completely.

Fixed
- The content-origin and debug node-bounds overlays were drawn once per edge, and not at all with no edges.
- Scroll-wheel zoom also scrolled a scrolling parent; it now consumes the scroll (both views). The gesture handlers
  used the first `updateView` and density they were given.

Changed (breaking)
- Zoom range: was fixed at 0.5 to 5. With the default `minZoom` a large graph can be zoomed out further, and
  `FIT_AND_CENTRE` zooms out further for it.
- Removed model fields and enums that the layout never used: `GraphLayoutCompoundGraph.kind`, `.collapsePolicy`,
  `.routeBoundary`, `GraphLayoutCompoundNode.kind`, `GraphLayoutCompoundEdge.kind`, `CompoundGraphLayout.routeBoundary`,
  and the enums `CompoundGraphKind`, `NodeKind`, `EdgeKind`, `CollapsePolicy`. Use `isCollapsed` for the collapsed
  state. `metadata` is kept.

Deprecated (to be removed in the release after 2.4.10)
- The flat graph view: `GraphLayoutView`, `GraphLayoutGraphState`, `GraphLayoutNode`, `GraphLayoutEdge`,
  `GraphLayoutIcons`, `ScalableBox` and `GraphLayoutGraphState.toCompoundGraphState()`. Use `CompoundGraphLayoutView`
  with `GraphLayoutCompoundGraphState`. `GraphLayoutViewState` stays.

### components

Fixed
- `TableView`: `tableHeader` and `tableFooter` ignored their `rowModifier`.

### code-editor

Fixed
- Autocomplete: an item whose `offset` is larger than the cursor position threw; the replaced range is now kept
  inside the text. `AutocompleteItemContent.offset` is documented.
