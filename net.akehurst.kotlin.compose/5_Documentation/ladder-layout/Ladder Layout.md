# Ladder layout

Package `net.akehurst.kotlin.compose.layout.ladder`, in the `layout-graph` module.

A ladder diagram draws things shaped like UML sequence diagrams, which do not lay out well as a node/edge graph.
The names are deliberately not UML names:

| Ladder            | Typical UML meaning   |
|-------------------|-----------------------|
| `LadderRail`      | lifeline              |
| `LadderRung`      | message               |
| `LadderBar`       | execution bar         |
| `LadderGroup`     | combined fragment     |
| `LadderGroupPart` | operand               |
| `LadderRungEnd.Frame` | gate of the interaction |
| `LadderRungEnd.Group` | gate of a combined fragment |
| `LadderRungEnd.Free`  | lost or found message end |

## Model

```kotlin
LadderModel(
    rails = listOf(LadderRail("a"), LadderRail("b")),   // left to right
    events = listOf(                                    // top to bottom
        LadderRung("call", from = "a", to = "b"),       // from == to is a self-rung
        LadderBarStart("busy", rail = "b"),             // starts on the line of the rung before it
        LadderGroup("g", rails = listOf("a", "b"), parts = listOf(
            LadderGroupPart("p1", events = listOf(/* ... */)),
            LadderGroupPart("p2", events = listOf(/* ... */)),
        )),
        LadderRung("reply", from = "b", to = "a"),
        LadderBarEnd("busy"),                           // ends on the line of the rung before it
    )
)
```

- Bars on one rail may nest; a nested bar is moved a little to the right. Rungs end on the edge of the innermost bar at their height.
- A group spans from the leftmost to the rightmost of its rails. Groups may nest; an outer group always reaches past the groups inside it.
- A rung's `from` and `to` are `LadderRungEnd`s; `LadderRung(id, "a", "b")` is short for `LadderRung(id, LadderRungEnd.Rail("a"), LadderRungEnd.Rail("b"))`.
  At least one end must be a rail. The other end may be:
  - `Frame(side)`: on the left or right edge of the diagram frame; without a frame, on the outer boundary of the ladder on that side.
    The line is at least `freeRungLength` long.
  - `Group(groupId, side)`: on the left or right edge of a group. The rung's rail may be inside or outside the group.
    The rung must be inside the group (in one of its parts, at any depth), so it is at a height inside the group; `validate()` reports it otherwise.
  - `Free(side)`: a point `LadderLayoutConfig.freeRungLength` to the left or right of the rail (or its bar), further out if the rung's texts need it.
  The view only places the end: symbols such as the filled dot of a lost or found message come from the rung's `GraphLayoutEdgeContent`.
  A START or END text is drawn beside that end of the line, for example a gate's name.
- `LadderModel.validate()` reports unknown rails and groups, rungs with no rail at either end, rungs that end on a group they are not inside, duplicate ids, bars that end without a start or never end, and groups without rails or parts. The layout still draws what it can.

## Content

`LadderLayoutState(id, model)` holds the content by id, like `GraphLayoutCompoundGraphState`:

- `addRailHeader(railId) { ... }`: the header box at the top of the rail (the caller draws the box).
- `addRungContent(rungId, GraphLayoutEdgeContent(...))`: the same type as graph edges, so the same end symbols, texts at START/MIDDLE/END, line colour, width and dash work unchanged. Texts are drawn above the line.
- `addGroupLabel(groupId) { ... }`: the label inside the group's tab ("alt", "loop"). The view draws the tab outline.
- `addGroupPartLabel(partId) { ... }`: optional label at the top left of a part (for example a condition).
- `addFrameLabel { ... }`: optional. Draws a frame round the whole diagram, rail headers included, with this label in a tab at its top left
  (the same cut-corner tab as a group). The frame, its tab and free rung ends count towards the diagram's size. Set `frameLabel = null` to remove it.
- `addFrameInfo(corner) { ... }`: optional information tab in a corner of the frame, `LadderFrameCorner.TOP_RIGHT`, `BOTTOM_LEFT` or
  `BOTTOM_RIGHT` (as in a framed view, for example the diagram's kind, version or status). Drawn only when the frame is. Each tab is the
  name tab mirrored, so its cut corner points into the frame: top right has lines on its left and bottom and its lower left corner cut;
  bottom left has lines on its top and right and its upper right corner cut; bottom right has lines on its top and left and its upper left
  corner cut. The frame is at least as wide as the name tab plus the top right tab, and as the two bottom tabs; the rail headers start
  below the taller top tab, and the frame grows at the bottom by the taller bottom tab, so rungs to the frame never end in a tab.
  `LadderFrameLayout.info` holds each tab's rectangle and where its content goes. Remove a tab from `frameInfoByCorner` to take it away.

Missing content is shown as a red placeholder, except part labels.

## View

```kotlin
LadderLayoutView(state, viewState, updateView, modifier, colors = LadderLayoutColors(), style = LadderLayoutStyle(), config = LadderLayoutConfig(), initialView = InitialViewPlacement.AS_GIVEN)
```

Pan and zoom work as in `CompoundGraphLayoutView`, with the same `GraphLayoutViewState`, `InitialViewPlacement` and `minZoom`/`maxZoom` (by default the diagram can be zoomed out until it fits, or to 0.5 if smaller, and in to 5).
`LadderLayoutConfig` holds the spacing, `LadderLayoutStyle` the line widths and dashes the view draws itself, and
`LadderLayoutColors` their colours. All lengths are in dp.

The engine, `LadderLayoutEngine`, is UI independent: it takes the model and the measured sizes of the caller's content (in dp)
and returns positions for everything.

## Not yet done

Timing, collapsing groups.
