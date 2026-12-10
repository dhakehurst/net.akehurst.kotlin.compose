package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp

/**
 * Options of [CompoundGraphLayoutView]: label placement, the gap at DIRECT edge ends, what happens when a new
 * layout replaces the one shown, and the zoom range. The defaults give the view's usual look and behaviour;
 * set only the options you need, for example `CompoundGraphLayoutOptions(focusNodeId = "a")`, and change one
 * with `copy`, for example `options.copy(stableRelayout = true)`.
 */
@Immutable
data class CompoundGraphLayoutOptions(
    /**
     * When true, an edge label that would overlap another edge label, a node, a container header or a bend of
     * its own edge slides along its own edge to the nearest place where it overlaps none of these; on an edge too
     * short for that it may sit beside the line. Labels that do not overlap stay put.
     */
    val avoidLabelOverlap: Boolean = true,
    /**
     * Where START and END labels of edges go (see [GraphLayoutEdgeText.position]). [EdgeLabelPlacement.BESIDE_LINE]
     * (the default) puts each beside its line near its end, clear of the end symbol, on the side where it crosses no
     * edge, as UML draws role names and multiplicities. [EdgeLabelPlacement.ON_LINE] puts it on the line, a fixed
     * distance from the end.
     */
    val endLabelPlacement: EdgeLabelPlacement = EdgeLabelPlacement.BESIDE_LINE,
    /**
     * What a START or END label beside its line does when there is no free place for it near its end:
     * [EdgeLabelWithoutRoom.OVERLAP_EDGES] (the default) keeps it there, over other edges' lines;
     * [EdgeLabelWithoutRoom.SLIDE_ALONG] moves it along its line to a free place. `RECTILINEAR` routing makes room
     * for these labels where a node side allows (see [CompoundLayoutEngine.layout]'s `edgeEndLabelSizesById`).
     */
    val endLabelWithoutRoom: EdgeLabelWithoutRoom = EdgeLabelWithoutRoom.OVERLAP_EDGES,
    /** Where MIDDLE labels of edges go: on the line (the default) or beside it at its middle. */
    val middleLabelPlacement: EdgeLabelPlacement = EdgeLabelPlacement.ON_LINE,
    /**
     * For [EdgeRouting.DIRECT]: space left between each end of an edge and the drawn border of its node,
     * so lines and end symbols stop just short of the node.
     */
    val directEdgeEndGap: Dp = DEFAULT_DIRECT_EDGE_END_GAP,
    /**
     * A node that stays where it is on the screen when a new layout replaces the one shown, for example the
     * node the user just expanded or collapsed. When it is in both layouts the view changes the offset (not the
     * zoom) so that its centre stays put, and calls the view's `updateView` with it; this takes the place of the
     * view's `initialView` for that layout. Otherwise, and for the first layout, `initialView` applies as usual.
     */
    val focusNodeId: String? = null,
    /**
     * Length of the animated transition when a new layout replaces the one shown (for the same state id):
     * nodes move and resize to their new places, new nodes fade in growing out of the node they belong to
     * or are connected to, removed nodes and edges fade out, and with [focusNodeId] the view moves with them
     * so the focus node stays still. Clicks are ignored while it runs. 0 (the default) switches at once.
     */
    val relayoutAnimationMillis: Int = 0,
    /**
     * When true, a new layout of the same state id starts from the one shown: nodes keep their layers and
     * their order within a layer, unless reordering gives fewer edge crossings (for layered layouts, see
     * [SugiyamaChildLayout]). The layout of a graph then depends on what was shown before. False (the default)
     * lays out each time from scratch.
     */
    val stableRelayout: Boolean = false,
    /**
     * The smallest zoom the user can zoom out to (pinch or scroll wheel), and the furthest
     * [InitialViewPlacement.FIT_AND_CENTRE] zooms out. Null (the default) is the zoom at which the whole graph
     * just fits the view, but at least down to 0.5 for a graph that is smaller than that.
     */
    val minZoom: Float? = null,
    /** The largest zoom the user can zoom in to (pinch or scroll wheel). */
    val maxZoom: Float = DEFAULT_MAX_ZOOM,
)
