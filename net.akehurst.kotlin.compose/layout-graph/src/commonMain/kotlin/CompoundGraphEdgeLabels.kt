package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
internal fun EdgeTextBubble(text: GraphLayoutEdgeText) {
    text.content()
}

internal data class EdgeAnchor(
    val point: GraphPoint,
    val angleRadians: Float
)

internal data class EdgeTextPlacement(
    val edgeId: String,
    val position: EdgeContentPosition,
    val texts: List<GraphLayoutEdgeText> = emptyList(),
    val isMissing: Boolean = false,
    /** Width across the edge of the end symbol at this label's end (START or END), in dp; 0 for none. */
    val symbolWidth: Float = 0f
)

internal fun routeAnchor(route: List<GraphPoint>, position: EdgeContentPosition): EdgeAnchor {
    if (route.isEmpty()) return EdgeAnchor(GraphPoint.ZERO, 0f)
    if (route.size == 1) return EdgeAnchor(route.first(), 0f)

    fun angle(from: GraphPoint, to: GraphPoint) = atan2(
        (to.y - from.y).toFloat(),
        (to.x - from.x).toFloat()
    )

    return when (position) {
        EdgeContentPosition.START -> EdgeAnchor(route.first(), angle(route[0], route[1]))
        EdgeContentPosition.END -> EdgeAnchor(route.last(), angle(route[route.lastIndex - 1], route.last()))
        EdgeContentPosition.MIDDLE -> {
            val segmentLengths = route.zipWithNext { start, end ->
                val dx = end.x - start.x
                val dy = end.y - start.y
                sqrt((dx * dx) + (dy * dy))
            }
            val totalLength = segmentLengths.sum()
            if (totalLength <= 0.0) {
                EdgeAnchor(route[route.size / 2], angle(route[0], route[1]))
            } else {
                val targetLength = totalLength / 2.0
                var traversed = 0.0
                var segmentIndex = 0
                while (segmentIndex < segmentLengths.lastIndex && traversed + segmentLengths[segmentIndex] < targetLength) {
                    traversed += segmentLengths[segmentIndex]
                    segmentIndex += 1
                }
                val start = route[segmentIndex]
                val end = route[segmentIndex + 1]
                val segmentLength = segmentLengths[segmentIndex].coerceAtLeast(1e-6)
                val ratio = ((targetLength - traversed) / segmentLength).coerceIn(0.0, 1.0)
                EdgeAnchor(
                    point = GraphPoint(
                        start.x + ((end.x - start.x) * ratio),
                        start.y + ((end.y - start.y) * ratio)
                    ),
                    angleRadians = angle(start, end)
                )
            }
        }
    }
}
/** The point [distance] along [route] from its start, with the direction of the segment it is on. */
internal fun pointAlongRoute(route: List<GraphPoint>, distance: Double): Pair<GraphPoint, Float> {
    if (route.isEmpty()) return GraphPoint.ZERO to 0f
    if (route.size == 1) return route.first() to 0f
    var remaining = distance.coerceAtLeast(0.0)
    for (i in 0 until route.lastIndex) {
        val a = route[i]
        val b = route[i + 1]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = sqrt(dx * dx + dy * dy)
        if (remaining <= len || i == route.lastIndex - 1) {
            val r = if (len <= 1e-9) 0.0 else (remaining / len).coerceIn(0.0, 1.0)
            return GraphPoint(a.x + dx * r, a.y + dy * r) to atan2(dy.toFloat(), dx.toFloat())
        }
        remaining -= len
    }
    return route.last() to 0f
}

internal fun routeLength(route: List<GraphPoint>): Double = route.zipWithNext { a, b ->
    val dx = b.x - a.x
    val dy = b.y - a.y
    sqrt(dx * dx + dy * dy)
}.sum()

/**
 * An edge label to place: its route, where on the route it goes, its size, its usual centre, whether it sits on its
 * line or beside it, and (beside it) how far it keeps from the line.
 */
internal data class EdgeLabelToPlace(
    val route: List<GraphPoint>,
    val position: EdgeContentPosition,
    val width: Float,
    val height: Float,
    val defaultCentre: Offset,
    val placement: EdgeLabelPlacement = EdgeLabelPlacement.ON_LINE,
    val clearance: Float = 0f,
    /** For a START or END label beside its line: what it does when there is no free place near its end. */
    val withoutRoom: EdgeLabelWithoutRoom = EdgeLabelWithoutRoom.SLIDE_ALONG,
    /**
     * The child area of the container that holds the label's edge, which the label must not leave (like a node, it is
     * given up only after the nodes); null for no limit (an edge at the top level).
     */
    val area: Rect? = null
)

/** Gap in dp between a START or END label beside its line and the line (beyond half the end symbol). */
internal const val END_LABEL_LINE_GAP = 3f

/** How many steps along its line a START or END label beside it may go when it does not slide. */
private const val NEAR_END_ALONG_STEPS = 1

/** How far along its route, as a part of the route's length, a label on its line may slide to keep off other lines. */
private const val LINE_FREE_REACH = 0.25

/** How many steps further out than just clear of its route a label beside its route may go. */
private const val BESIDE_STEPS = 8

/**
 * Centres for edge labels, in the coordinates of the routes.
 *
 * A label leaving its [area][EdgeLabelToPlace.area] counts as overlapping a node. Where its route itself runs outside
 * the area (the router keeps routes in their container, not always in its child area), a label on that part of the
 * route moves along or beside it to a place inside; only when the nodes are given up may it leave the area.
 *
 * A label [on its line][EdgeLabelPlacement.ON_LINE] goes at its usual centre unless there it overlaps a label placed
 * before it, one of [obstacles] (the nodes and container headers), a bend of its own route or one of the [segments]
 * of the other edges. Then it slides along its own route, in steps of [step], to the nearest centre where it overlaps
 * none of these, at most a quarter of the route's length away. When there is none, the other edges are given up: it
 * keeps its usual centre if that is free of the rest, or slides to the nearest centre that is; where the route is too
 * short for that (a short edge between two nodes), it may also sit beside the route instead of on it. The bends are given up next, then the nodes; if a label
 * still finds no place it keeps its usual centre.
 *
 * A label [beside its line][EdgeLabelPlacement.BESIDE_LINE] takes the first of [besideCandidates] where it overlaps
 * no label placed before it, none of [obstacles] and none of the [segments] of the edges (its own included; a segment
 * keeps half of [step] from the label), and where no segment passes between it and its own line. The
 * segments are given up first, then the obstacles; if it still finds no place it keeps its usual centre.
 *
 * With [avoidOverlap] false every label keeps its usual centre.
 */
internal fun placeEdgeLabels(
    labels: List<EdgeLabelToPlace>,
    obstacles: List<Rect>,
    step: Float,
    edgeTextDistance: Float,
    avoidOverlap: Boolean,
    segments: List<Pair<Offset, Offset>> = emptyList()
): List<Offset> {
    if (!avoidOverlap) return labels.map { it.defaultCentre }
    val placed = mutableListOf<Rect>()
    fun box(centre: Offset, l: EdgeLabelToPlace) =
        Rect(centre.x - l.width / 2f, centre.y - l.height / 2f, centre.x + l.width / 2f, centre.y + l.height / 2f)
    // Touching edges are not an overlap.
    fun Rect.hits(o: Rect) = left < o.right - 0.5f && o.left < right - 0.5f && top < o.bottom - 0.5f && o.top < bottom - 0.5f
    fun Rect.holds(p: GraphPoint) = p.x > left + 0.5f && p.x < right - 0.5f && p.y > top + 0.5f && p.y < bottom - 0.5f

    // Outside its area, a label overlaps the container's border or what is outside it.
    fun Rect.leaves(area: Rect?) = null != area &&
        (left < area.left - 0.5f || top < area.top - 0.5f || right > area.right + 0.5f || bottom > area.bottom + 0.5f)
    val gap = step.coerceAtLeast(1f)
    return labels.map { l ->
        if (EdgeLabelPlacement.BESIDE_LINE == l.placement) {
            val near = segmentsNear(l, segments, gap)

            val slides = EdgeLabelWithoutRoom.SLIDE_ALONG == l.withoutRoom || EdgeContentPosition.MIDDLE == l.position

            // Free of labels, nodes and edges at level 0; of labels and nodes at 1; of labels at 2. At levels 0 and 1
            // no other line may pass between the label and its own line, so it is not taken for that line's label.
            fun fitsBeside(place: BesidePlace, level: Int): Boolean {
                val b = box(place.centre, l)
                // A label that does not slide stays near its end, where at level 1 it may also cover other lines.
                val betweenRule = 2 > level && (slides || 0 == level)
                return placed.none { it.hits(b) } &&
                    (2 <= level || (obstacles.none { it.hits(b) } && !b.leaves(l.area))) &&
                    (1 <= level || near.none { (a, z) -> segmentCrossesBox(a, z, b.inflate(gap / 2f)) }) &&
                    (!betweenRule || near.none { (a, z) -> segmentsCross(place.onLine, place.centre, a, z) })
            }
            val candidates = if (slides) besideCandidates(l, step, gap) else besideCandidates(l, step, gap, NEAR_END_ALONG_STEPS)
            val centre = (0..2).firstNotNullOfOrNull { level ->
                candidates.firstOrNull { fitsBeside(it, level) }?.centre
            } ?: l.defaultCentre
            placed += box(centre, l)
            return@map centre
        }
        val bends = if (l.route.size > 2) l.route.subList(1, l.route.lastIndex) else emptyList()
        val ownSegments = l.route.zipWithNext { a, b -> Offset(a.x.toFloat(), a.y.toFloat()) to Offset(b.x.toFloat(), b.y.toFloat()) }.toSet()
        val otherLines = segmentsNear(l, segments, gap).filter { it !in ownSegments }

        // How strict a place must be: 0 = free of labels, nodes and bends (and of other lines when [clearOfLines]);
        // 1 = free of labels and nodes; 2 = free of labels.
        fun fits(b: Rect, level: Int, clearOfLines: Boolean = false) =
            placed.none { it.hits(b) } &&
                (level >= 2 || (obstacles.none { it.hits(b) } && !b.leaves(l.area))) &&
                (level >= 1 || bends.none { b.holds(it) }) &&
                (!clearOfLines || otherLines.none { (a, z) -> segmentCrossesBox(a, z, b) })
        val default = box(l.defaultCentre, l)
        val length = routeLength(l.route)
        val d0 = when (l.position) {
            EdgeContentPosition.START -> min(edgeTextDistance.toDouble(), length)
            EdgeContentPosition.MIDDLE -> length / 2.0
            EdgeContentPosition.END -> max(length - edgeTextDistance, 0.0)
        }
        val safeStep = step.coerceAtLeast(1f).toDouble()
        val maxK = (length / safeStep).toInt() + 1
        // Places in order of preference: on the route, nearest first; then beside it, closest to it first
        // (up to [BESIDE_STEPS] steps further out than just clear of the line).
        // On its line only, at most [LINE_FREE_REACH] of the route's length from its usual centre: a label that slides
        // off other lines stays near where it belongs.
        val lineFreeK = (LINE_FREE_REACH * length / safeStep).toInt()
        fun candidates(onLineOnly: Boolean = false): Sequence<Offset> = sequence {
            for (out in -1..(if (onLineOnly) -1 else BESIDE_STEPS)) {
                for (k in 0..(if (onLineOnly) lineFreeK else maxK)) {
                    for (sign in if (k == 0) intArrayOf(1) else intArrayOf(1, -1)) {
                        val d = d0 + sign * k * safeStep
                        if (d < 0.0 || d > length) continue
                        val (p, angle) = pointAlongRoute(l.route, d)
                        val c = Offset(p.x.toFloat(), p.y.toFloat())
                        if (out < 0) {
                            yield(c)
                        } else if (abs(cos(angle)) >= abs(sin(angle))) {
                            val dy = l.height / 2f + gap + out * gap
                            yield(Offset(c.x, c.y - dy))
                            yield(Offset(c.x, c.y + dy))
                        } else {
                            val dx = l.width / 2f + gap + out * gap
                            yield(Offset(c.x + dx, c.y))
                            yield(Offset(c.x - dx, c.y))
                        }
                    }
                }
            }
        }
        // First on its own line, nearest first, clear of other lines too; else as near as it can be.
        val centre = candidates(onLineOnly = true).firstOrNull { fits(box(it, l), 0, clearOfLines = true) }
            ?: if (fits(default, 0)) {
                l.defaultCentre
            } else {
                (0..2).firstNotNullOfOrNull { level -> candidates().firstOrNull { fits(box(it, l), level) } } ?: l.defaultCentre
            }
        placed += box(centre, l)
        centre
    }
}

internal fun edgeTextOffset(position: EdgeContentPosition, angleRadians: Float, distance: Float): Offset {
    return when (position) {
        EdgeContentPosition.START -> Offset(
            x = cos(angleRadians) * distance,
            y = sin(angleRadians) * distance
        )

        EdgeContentPosition.END -> Offset(
            x = -cos(angleRadians) * distance,
            y = -sin(angleRadians) * distance
        )

        EdgeContentPosition.MIDDLE -> Offset.Zero
    }
}

/** The last placed edge label centres, kept while their inputs (the key) are unchanged. */
internal class LabelCentresCache {
    private var key: Any? = null
    private var centres: List<Offset> = emptyList()

    fun get(key: Any, compute: () -> List<Offset>): List<Offset> {
        if (key != this.key) {
            centres = compute()
            this.key = key
        }
        return centres
    }
}

/**
 * The sizes in dp (rounded up to whole dp) of the START and END labels of [placements], measured at [sizes] (px),
 * when they go beside their line ([endLabelPlacement]); otherwise none.
 */
internal fun endLabelSizes(
    endLabelPlacement: EdgeLabelPlacement,
    placements: List<EdgeTextPlacement>,
    sizes: List<Pair<Int, Int>>,
    density: Double
): Map<String, EdgeEndLabelSizes> {
    // Only labels beside their line need room between the lines.
    if (EdgeLabelPlacement.BESIDE_LINE != endLabelPlacement) return emptyMap()
    val result = mutableMapOf<String, EdgeEndLabelSizes>()
    placements.forEachIndexed { i, p ->
        if (!p.isMissing && EdgeContentPosition.MIDDLE != p.position) {
            val (w, h) = sizes[i]
            val size = GraphSize(ceilDp(w / density), ceilDp(h / density))
            val sizes0 = result[p.edgeId] ?: EdgeEndLabelSizes()
            result[p.edgeId] = if (EdgeContentPosition.START == p.position) sizes0.copy(start = size) else sizes0.copy(end = size)
        }
    }
    return result
}

/** The texts of one label of an edge, one above the other, faded by [alpha], on a [highlight] background if given. */
@Composable
private fun EdgeLabel(placement: EdgeTextPlacement, alpha: Float, highlight: Color?, onHover: (String?) -> Unit) {
    val faded = if (1f > alpha) Modifier.graphicsLayer(alpha = alpha) else Modifier
    val highlighted = highlight?.let { Modifier.background(it) } ?: Modifier
    Column(faded.then(highlighted).labelHover(placement.edgeId, onHover)) {
        placement.texts.forEach { text -> key(text.compositionKey) { EdgeTextBubble(text) } }
    }
}

/** Reports to [onHover] when the pointer moves onto this label of [edgeId] (the id) and off it (null). */
private fun Modifier.labelHover(edgeId: String, onHover: (String?) -> Unit): Modifier = pointerInput(edgeId) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            when (event.type) {
                PointerEventType.Enter -> onHover(edgeId)
                PointerEventType.Exit -> onHover(null)
                else -> Unit
            }
        }
    }
}

/**
 * How [placement]'s label sits on its edge: [endLabelPlacement] for a START or END label, [middleLabelPlacement] for a
 * MIDDLE one; but the middle label of a self loop goes beside the loop, which is too small to hold it.
 */
private fun labelPlacementOf(
    placement: EdgeTextPlacement,
    layoutResult: CompoundLayoutResult,
    endLabelPlacement: EdgeLabelPlacement,
    middleLabelPlacement: EdgeLabelPlacement
): EdgeLabelPlacement {
    val selfLoop = layoutResult.edgeEndpointsByEdgeId[placement.edgeId]?.let { (s, t) -> s == t } ?: false
    return when {
        EdgeContentPosition.MIDDLE != placement.position -> endLabelPlacement
        selfLoop -> EdgeLabelPlacement.BESIDE_LINE
        else -> middleLabelPlacement
    }
}

/** The edge labels, placed next to their edges (sliding along them when [avoidLabelOverlap] is set). */
@Composable
internal fun EdgeLabelsLayer(
    edgeTextPlacements: List<EdgeTextPlacement>,
    layoutResult: CompoundLayoutResult,
    edgeAlpha: Map<String, Float>,
    avoidLabelOverlap: Boolean,
    endLabelPlacement: EdgeLabelPlacement,
    middleLabelPlacement: EdgeLabelPlacement,
    totalWidth: Double,
    totalHeight: Double,
    globalToViewportOffsetX: Double,
    globalToViewportOffsetY: Double,
    /** What START and END labels beside their line do when there is no free place near their end. */
    endLabelWithoutRoom: EdgeLabelWithoutRoom = EdgeLabelWithoutRoom.OVERLAP_EDGES,
    /** Gets the measured sizes (in dp, whole dp rounded up) of the START and END labels beside their line. */
    onEndLabelsMeasured: (Map<String, EdgeEndLabelSizes>) -> Unit = {},
    /** Gets the measured sizes (in dp, whole dp rounded up) of the MIDDLE labels on their line. */
    onMiddleLabelsMeasured: (Map<String, GraphSize>) -> Unit = {},
    /** The edge whose labels get a [highlightColor] background, if any. */
    highlightedEdgeId: String? = null,
    highlightColor: Color = Color.Transparent,
    /** Called with an edge's id when the pointer moves onto one of its labels, and with null when it leaves. */
    onLabelHover: (String?) -> Unit = {},
    /**
     * Gets the layout and the labels as placed on it, in dp, each time the labels are placed again, and an empty list
     * once per layout without labels; null for none.
     */
    onLabelsPlaced: ((CompoundLayoutResult, List<PlacedEdgeLabel>) -> Unit)? = null,
    /**
     * Places the labels again, and so reports them, when it changes though nothing else did: the view passes whether a
     * transition is drawn, so the end of one is reported even when its last frame equals the new layout.
     */
    placementKey: Any? = null,
) {
    if (edgeTextPlacements.isNotEmpty()) {
        val labelCentresCache = remember { LabelCentresCache() }
        Layout(
            content = {
                edgeTextPlacements.forEach { placement ->
                    // Keyed by edge and position, so state remembered in a label stays with it when other labels come or go.
                    key(placement.edgeId, placement.position) {
                        val labelAlpha = edgeAlpha[placement.edgeId] ?: 1f
                        if (placement.isMissing) {
                            MissingEdgeContent(placement.edgeId)
                        } else {
                            EdgeLabel(placement, labelAlpha, if (placement.edgeId == highlightedEdgeId) highlightColor else null, onLabelHover)
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val (viewportWidth, viewportHeight) = constraints.viewportSize(totalWidth, totalHeight)
            val placeables = measurables.map { m ->
                m.measure(Constraints(minWidth = 0, maxWidth = Constraints.Infinity, minHeight = 0, maxHeight = Constraints.Infinity))
            }
            onEndLabelsMeasured(endLabelSizes(endLabelPlacement, edgeTextPlacements, placeables.map { it.width to it.height }, density.toDouble()))
            onMiddleLabelsMeasured(
                middleLabelSizes(middleLabelPlacement, edgeTextPlacements, placeables.map { it.width to it.height }, density.toDouble(), layoutResult)
            )
            // Placing the labels (with overlap avoidance) is only redone when the layout,
            // the labels or their sizes change, not on every measure pass.
            val cacheKey = listOf(
                layoutResult, edgeTextPlacements, placeables.map { it.width to it.height }, avoidLabelOverlap,
                endLabelPlacement, middleLabelPlacement, endLabelWithoutRoom, density, placementKey
            )
            val centres = labelCentresCache.get(cacheKey) {
                val edgeTextDistance = 18.dp.toPx()
                val step = 4.dp.toPx()
                val labels = edgeTextPlacements.mapIndexed { index, placement ->
                    val route = layoutResult.edgeRoutesByEdgeId[placement.edgeId].orEmpty()
                    val anchor = routeAnchor(route, placement.position)
                    val textOffset = edgeTextOffset(placement.position, anchor.angleRadians, edgeTextDistance)
                    val onLine = EdgeLabelToPlace(
                        route = route,
                        position = placement.position,
                        area = labelAreaOf(layoutResult, placement.edgeId),
                        width = placeables[index].width.toFloat(),
                        height = placeables[index].height.toFloat(),
                        defaultCentre = Offset(
                            anchor.point.x.toFloat() + textOffset.x,
                            anchor.point.y.toFloat() + textOffset.y
                        )
                    )
                    val placementHere = labelPlacementOf(placement, layoutResult, endLabelPlacement, middleLabelPlacement)
                    if (EdgeLabelPlacement.ON_LINE == placementHere || 2 > route.size) {
                        onLine
                    } else {
                        // Clear of the end symbol (half its width) and close to its own line, so it reads as that
                        // line's label (the layout leaves a wider gap to the next line, see RouteSpreader).
                        val beside = onLine.copy(
                            placement = EdgeLabelPlacement.BESIDE_LINE,
                            clearance = (placement.symbolWidth / 2f + END_LABEL_LINE_GAP).dp.toPx(),
                            withoutRoom = endLabelWithoutRoom
                        )
                        beside.copy(defaultCentre = besideCandidates(beside, step, step).firstOrNull()?.centre ?: onLine.defaultCentre)
                    }
                }
                val segments = layoutResult.edgeRoutesByEdgeId.keys.sorted().flatMap { id ->
                    layoutResult.edgeRoutesByEdgeId.getValue(id).zipWithNext { a, b ->
                        Offset(a.x.toFloat(), a.y.toFloat()) to Offset(b.x.toFloat(), b.y.toFloat())
                    }
                }
                // Leaf nodes, and the part of an expanded container above its child area (its header).
                val nodeRects = layoutResult.nodeLayoutsById.values
                    .sortedBy { it.nodeId }
                    .mapNotNull {
                        val childArea = if (it.isContainer) layoutResult.graphLayoutsById[it.nodeId] else null
                        val bottom = childArea?.globalOffsetY ?: (it.globalY + it.height)
                        if (bottom <= it.globalY) null
                        else Rect(it.globalX.toFloat(), it.globalY.toFloat(), (it.globalX + it.width).toFloat(), bottom.toFloat())
                    }
                placeEdgeLabels(labels, nodeRects, step, edgeTextDistance, avoidLabelOverlap, segments).also { centres ->
                    // Reported in dp, without the placeholders of missing content.
                    onLabelsPlaced?.let { report ->
                        val toDp = 1.0 / density
                        val placed = edgeTextPlacements.indices.filterNot { edgeTextPlacements[it].isMissing }.map { i ->
                            val c = centres[i]
                            val l = labels[i]
                            PlacedEdgeLabel(
                                edgeId = edgeTextPlacements[i].edgeId,
                                position = edgeTextPlacements[i].position,
                                bounds = CompoundRect(
                                    (c.x - l.width / 2f) * toDp, (c.y - l.height / 2f) * toDp,
                                    (c.x + l.width / 2f) * toDp, (c.y + l.height / 2f) * toDp
                                )
                            )
                        }
                        report(layoutResult.scaledBy(toDp), placed)
                    }
                }
            }
            layout(viewportWidth, viewportHeight) {
                centres.forEachIndexed { index, centre ->
                    val anchorX = centre.x + globalToViewportOffsetX.toFloat()
                    val anchorY = centre.y + globalToViewportOffsetY.toFloat()
                    placeables[index].placeRelative(
                        x = (anchorX - (placeables[index].width / 2f)).roundToInt(),
                        y = (anchorY - (placeables[index].height / 2f)).roundToInt()
                    )
                }
            }
        }
    } else {
        NoLabelsPlaced(layoutResult, onLabelsPlaced, placementKey)
    }
}
