package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where [CompoundGraphLayoutView] puts the graph when it is first laid out. */
enum class InitialViewPlacement {
    /** The view state is left as given (by default the graph's top left corner is at the view's top left). */
    AS_GIVEN,
    /** Centred in the view, at zoom 1. */
    CENTRE,
    /** Zoomed out so the whole graph fits the view (never zoomed in beyond 1), and centred. */
    FIT_AND_CENTRE
}

/**
 * The view state that puts a graph of [graphWidth] x [graphHeight] in a view of [viewWidth] x [viewHeight]
 * (all in pixels) as [placement] says, or null for [InitialViewPlacement.AS_GIVEN].
 */
internal fun initialViewState(
    placement: InitialViewPlacement,
    graphWidth: Float, graphHeight: Float,
    viewWidth: Float, viewHeight: Float,
    /** FIT_AND_CENTRE zooms out no further than this. */
    minZoom: Float = DEFAULT_MIN_ZOOM,
): GraphLayoutViewState? {
    val zoom = when (placement) {
        InitialViewPlacement.AS_GIVEN -> return null
        InitialViewPlacement.CENTRE -> 1f
        InitialViewPlacement.FIT_AND_CENTRE -> {
            val fit = min(viewWidth / graphWidth.coerceAtLeast(1f), viewHeight / graphHeight.coerceAtLeast(1f))
            fit.coerceIn(minOf(minZoom, 1f), 1f)
        }
    }
    return GraphLayoutViewState(
        zoom = zoom,
        offset = Offset((viewWidth - graphWidth * zoom) / 2f, (viewHeight - graphHeight * zoom) / 2f)
    )
}

/**
 * The smallest zoom a graph that fits the view can be zoomed out to, when no `minZoom` is given;
 * also used when the sizes needed to fit the graph are not known yet.
 */
internal const val DEFAULT_MIN_ZOOM = 0.5f
/** Default for [CompoundGraphLayoutOptions.maxZoom] and the `maxZoom` of the ladder view. */
const val DEFAULT_MAX_ZOOM = 5f

/**
 * The smallest zoom the user can zoom out to: [minZoom] when given, otherwise the zoom at which a graph of
 * [graphWidth] x [graphHeight] just fits a view of [viewWidth] x [viewHeight] (all in pixels), but never more
 * than [DEFAULT_MIN_ZOOM], so a small graph can still be zoomed out a little.
 */
internal fun effectiveMinZoom(minZoom: Float?, graphWidth: Float, graphHeight: Float, viewWidth: Float, viewHeight: Float): Float {
    if (minZoom != null) return minZoom
    if (graphWidth <= 0f || graphHeight <= 0f || viewWidth <= 0f || viewHeight <= 0f) return DEFAULT_MIN_ZOOM
    return min(min(viewWidth / graphWidth, viewHeight / graphHeight), DEFAULT_MIN_ZOOM)
}
internal const val scrollZoomSensitivity = 0.06f

internal fun zoomAboutPointer(
    state: GraphLayoutViewState,
    pointer: Offset,
    targetZoom: Float,
    minZoom: Float = DEFAULT_MIN_ZOOM,
    maxZoom: Float = DEFAULT_MAX_ZOOM,
): GraphLayoutViewState {
    val clampedZoom = targetZoom.coerceIn(minZoom, maxZoom)
    if (clampedZoom == state.zoom) return state

    val zoomFactor = clampedZoom / state.zoom
    val offsetAfterZoom = pointer - ((pointer - state.offset) * zoomFactor)
    return GraphLayoutViewState(zoom = clampedZoom, offset = offsetAfterZoom)
}

internal fun applyPanAndZoomGesture(
    state: GraphLayoutViewState,
    centroid: Offset,
    pan: Offset,
    zoomChange: Float,
    minZoom: Float = DEFAULT_MIN_ZOOM,
    maxZoom: Float = DEFAULT_MAX_ZOOM,
): GraphLayoutViewState {
    val zoomed = zoomAboutPointer(state, centroid, state.zoom * zoomChange, minZoom, maxZoom)
    return zoomed.copy(offset = zoomed.offset + pan)
}

internal fun zoomFactorFromScrollDelta(deltaY: Float, density: Float): Float {
    val safeDensity = density.coerceAtLeast(0.0001f)
    val boundedDelta = (deltaY / safeDensity).coerceIn(-10f, 10f)
    return exp(-boundedDelta * scrollZoomSensitivity)
}

/** A layout as it was shown: the layout, its top left corner (in the layout's pixels) and the view state. */
internal data class ShownPlacement(
    val layout: CompoundLayoutResult,
    val minX: Double,
    val minY: Double,
    val viewState: GraphLayoutViewState,
    val nodeAlpha: Map<String, Float> = emptyMap(),
    val edgeAlpha: Map<String, Float> = emptyMap(),
)

internal class ShownPlacementHolder {
    var last: ShownPlacement? = null
}

/**
 * For a new layout, the view state [to] that keeps the focus node still, replacing [from];
 * [screen] is where the focus node's centre stays on the screen.
 */
internal data class FocusPlacement(val from: GraphLayoutViewState, val to: GraphLayoutViewState, val screen: Offset)

/**
 * The box around everything drawn for [layout]: its nodes, edge routes and port labels, and [edgeLabels] (the edge
 * labels as placed on it, in the layout's coordinates). With nothing in it, the box from (0, 0) to (100, 100).
 */
internal fun drawingBounds(layout: CompoundLayoutResult, edgeLabels: List<CompoundRect> = emptyList()): CompoundRect {
    val nodes = layout.nodeLayoutsById.values
    val points = layout.edgeRoutesByEdgeId.values.flatten()
    val labels = layout.portLabelBoundsById.values + edgeLabels
    return CompoundRect(
        left = listOfNotNull(nodes.minOfOrNull { it.globalX }, points.minOfOrNull { it.x }, labels.minOfOrNull { it.left }).minOrNull() ?: 0.0,
        top = listOfNotNull(nodes.minOfOrNull { it.globalY }, points.minOfOrNull { it.y }, labels.minOfOrNull { it.top }).minOrNull() ?: 0.0,
        right = listOfNotNull(nodes.maxOfOrNull { it.globalX + it.width }, points.maxOfOrNull { it.x }, labels.maxOfOrNull { it.right })
            .maxOrNull() ?: 100.0,
        bottom = listOfNotNull(nodes.maxOfOrNull { it.globalY + it.height }, points.maxOfOrNull { it.y }, labels.maxOfOrNull { it.bottom })
            .maxOrNull() ?: 100.0,
    )
}

/**
 * The view state that keeps [focusNodeId]'s centre at the screen position it had in [previous], when
 * [layout] replaces it; null when there is no focus node, no previous layout, the layout is the same, or the
 * node is not in both. A point p of a layout is drawn at offset + zoom * (p - (minX, minY)).
 */
internal fun focusPlacementFor(
    previous: ShownPlacement?,
    layout: CompoundLayoutResult,
    minX: Double,
    minY: Double,
    focusNodeId: String?,
    viewState: GraphLayoutViewState,
): FocusPlacement? {
    if (focusNodeId == null || previous == null || previous.layout === layout) return null
    val old = previous.layout.nodeLayoutsById[focusNodeId] ?: return null
    val new = layout.nodeLayoutsById[focusNodeId] ?: return null
    val pv = previous.viewState
    val screenX = pv.offset.x + pv.zoom * (old.globalX + old.width / 2.0 - previous.minX).toFloat()
    val screenY = pv.offset.y + pv.zoom * (old.globalY + old.height / 2.0 - previous.minY).toFloat()
    val zoom = viewState.zoom
    val offset = Offset(
        screenX - zoom * (new.globalX + new.width / 2.0 - minX).toFloat(),
        screenY - zoom * (new.globalY + new.height / 2.0 - minY).toFloat(),
    )
    return FocusPlacement(viewState, GraphLayoutViewState(zoom = zoom, offset = offset), Offset(screenX, screenY))
}

/** The size of a full-graph layer: the constraints where bounded, otherwise the graph's size. */
internal fun Constraints.viewportSize(totalWidth: Double, totalHeight: Double): Pair<Int, Int> {
    val width = if (hasBoundedWidth) maxWidth else totalWidth.roundToInt().coerceAtLeast(minWidth)
    val height = if (hasBoundedHeight) maxHeight else totalHeight.roundToInt().coerceAtLeast(minHeight)
    return width to height
}

/** How far the edge labels reach past the rest of the drawing on each side; 0 or more. */
internal data class EdgeLabelMargin(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    /** [bounds] grown by this margin on each side. */
    fun around(bounds: CompoundRect) = CompoundRect(bounds.left - left, bounds.top - top, bounds.right + right, bounds.bottom + bottom)

    /** On each side, the larger of this margin and [other]. */
    fun atLeast(other: EdgeLabelMargin) = EdgeLabelMargin(
        max(left, other.left), max(top, other.top), max(right, other.right), max(bottom, other.bottom)
    )

    companion object {
        val NONE = EdgeLabelMargin(0.0, 0.0, 0.0, 0.0)

        /** The margin from the drawing [without] its edge labels to the drawing [with] them. */
        fun of(without: CompoundRect, with: CompoundRect) = EdgeLabelMargin(
            without.left - with.left, without.top - with.top, with.right - without.right, with.bottom - without.bottom
        )
    }
}
