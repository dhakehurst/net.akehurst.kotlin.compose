package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.min

@Composable
internal fun EdgeTextBubble(text: GraphLayoutEdgeText) {
    text.content()
}

internal data class EdgeAnchor(
    val point: Pair<Double, Double>,
    val angleRadians: Float
)

internal data class EdgeTextPlacement(
    val edgeId: String,
    val position: EdgeContentPosition,
    val texts: List<GraphLayoutEdgeText> = emptyList(),
    val isMissing: Boolean = false
)

internal fun routeAnchor(route: List<Pair<Double, Double>>, position: EdgeContentPosition): EdgeAnchor {
    if (route.isEmpty()) return EdgeAnchor(0.0 to 0.0, 0f)
    if (route.size == 1) return EdgeAnchor(route.first(), 0f)

    fun angle(from: Pair<Double, Double>, to: Pair<Double, Double>) = atan2(
        (to.second - from.second).toFloat(),
        (to.first - from.first).toFloat()
    )

    return when (position) {
        EdgeContentPosition.START -> EdgeAnchor(route.first(), angle(route[0], route[1]))
        EdgeContentPosition.END -> EdgeAnchor(route.last(), angle(route[route.lastIndex - 1], route.last()))
        EdgeContentPosition.MIDDLE -> {
            val segmentLengths = route.zipWithNext { start, end ->
                val dx = end.first - start.first
                val dy = end.second - start.second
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
                    point = (
                        start.first + ((end.first - start.first) * ratio)
                    ) to (
                        start.second + ((end.second - start.second) * ratio)
                    ),
                    angleRadians = angle(start, end)
                )
            }
        }
    }
}
/** The point [distance] along [route] from its start, with the direction of the segment it is on. */
internal fun pointAlongRoute(route: List<Pair<Double, Double>>, distance: Double): Pair<Pair<Double, Double>, Float> {
    if (route.isEmpty()) return (0.0 to 0.0) to 0f
    if (route.size == 1) return route.first() to 0f
    var remaining = distance.coerceAtLeast(0.0)
    for (i in 0 until route.lastIndex) {
        val a = route[i]
        val b = route[i + 1]
        val dx = b.first - a.first
        val dy = b.second - a.second
        val len = sqrt(dx * dx + dy * dy)
        if (remaining <= len || i == route.lastIndex - 1) {
            val r = if (len <= 1e-9) 0.0 else (remaining / len).coerceIn(0.0, 1.0)
            return (a.first + dx * r to a.second + dy * r) to atan2(dy.toFloat(), dx.toFloat())
        }
        remaining -= len
    }
    return route.last() to 0f
}

internal fun routeLength(route: List<Pair<Double, Double>>): Double = route.zipWithNext { a, b ->
    val dx = b.first - a.first
    val dy = b.second - a.second
    sqrt(dx * dx + dy * dy)
}.sum()

/** An edge label to place: its route, where on the route it goes, its size, and its usual centre. */
internal data class EdgeLabelToPlace(
    val route: List<Pair<Double, Double>>,
    val position: EdgeContentPosition,
    val width: Float,
    val height: Float,
    val defaultCentre: Offset
)

/**
 * Centres for edge labels, in the coordinates of the routes.
 *
 * Each label goes at its usual centre unless that overlaps a label placed before it. Then it slides along
 * its own route, in steps of [step], to the nearest centre where it overlaps neither a placed label nor one
 * of [obstacles] (the nodes). If there is no such place it keeps its usual centre.
 * With [avoidOverlap] false every label keeps its usual centre.
 */
internal fun placeEdgeLabels(
    labels: List<EdgeLabelToPlace>,
    obstacles: List<Rect>,
    step: Float,
    edgeTextDistance: Float,
    avoidOverlap: Boolean
): List<Offset> {
    if (!avoidOverlap) return labels.map { it.defaultCentre }
    val placed = mutableListOf<Rect>()
    fun box(centre: Offset, l: EdgeLabelToPlace) =
        Rect(centre.x - l.width / 2f, centre.y - l.height / 2f, centre.x + l.width / 2f, centre.y + l.height / 2f)
    // Touching edges are not an overlap.
    fun Rect.hits(o: Rect) = left < o.right - 0.5f && o.left < right - 0.5f && top < o.bottom - 0.5f && o.top < bottom - 0.5f
    return labels.map { l ->
        val default = box(l.defaultCentre, l)
        val centre = if (placed.none { it.hits(default) }) {
            l.defaultCentre
        } else {
            val length = routeLength(l.route)
            val d0 = when (l.position) {
                EdgeContentPosition.START -> min(edgeTextDistance.toDouble(), length)
                EdgeContentPosition.MIDDLE -> length / 2.0
                EdgeContentPosition.END -> max(length - edgeTextDistance, 0.0)
            }
            val safeStep = step.coerceAtLeast(1f).toDouble()
            val maxK = (length / safeStep).toInt() + 1
            var found: Offset? = null
            for (k in 1..maxK) {
                for (sign in intArrayOf(1, -1)) {
                    val d = d0 + sign * k * safeStep
                    if (d < 0.0 || d > length) continue
                    val (p, _) = pointAlongRoute(l.route, d)
                    val c = Offset(p.first.toFloat(), p.second.toFloat())
                    val b = box(c, l)
                    if (placed.none { it.hits(b) } && obstacles.none { it.hits(b) }) {
                        found = c
                        break
                    }
                }
                if (found != null) break
            }
            found ?: l.defaultCentre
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

/** The edge labels, placed next to their edges (sliding along them when [avoidLabelOverlap] is set). */
@Composable
internal fun EdgeLabelsLayer(
    edgeTextPlacements: List<EdgeTextPlacement>,
    layoutResult: CompoundLayoutResult,
    edgeAlpha: Map<String, Float>,
    avoidLabelOverlap: Boolean,
    totalWidth: Double,
    totalHeight: Double,
    globalToViewportOffsetX: Double,
    globalToViewportOffsetY: Double,
) {
    if (edgeTextPlacements.isNotEmpty()) {
        val labelCentresCache = remember { LabelCentresCache() }
        Layout(
            content = {
                edgeTextPlacements.forEach { placement ->
                    val labelAlpha = edgeAlpha[placement.edgeId] ?: 1f
                    if (placement.isMissing) {
                        MissingEdgeContent(placement.edgeId)
                    } else {
                        Column(if (labelAlpha < 1f) Modifier.graphicsLayer(alpha = labelAlpha) else Modifier) {
                            placement.texts.forEach { text ->
                                EdgeTextBubble(text)
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val (viewportWidth, viewportHeight) = constraints.viewportSize(totalWidth, totalHeight)
            val placeables = measurables.map { m ->
                m.measure(Constraints(minWidth = 0, maxWidth = Constraints.Infinity, minHeight = 0, maxHeight = Constraints.Infinity))
            }
            // Placing the labels (with overlap avoidance) is only redone when the layout,
            // the labels or their sizes change, not on every measure pass.
            val cacheKey = listOf(layoutResult, edgeTextPlacements, placeables.map { it.width to it.height }, avoidLabelOverlap, density)
            val centres = labelCentresCache.get(cacheKey) {
                val edgeTextDistance = 18.dp.toPx()
                val labels = edgeTextPlacements.mapIndexed { index, placement ->
                    val route = layoutResult.edgeRoutesByEdgeId[placement.edgeId].orEmpty()
                    val anchor = routeAnchor(route, placement.position)
                    val textOffset = edgeTextOffset(placement.position, anchor.angleRadians, edgeTextDistance)
                    EdgeLabelToPlace(
                        route = route,
                        position = placement.position,
                        width = placeables[index].width.toFloat(),
                        height = placeables[index].height.toFloat(),
                        defaultCentre = Offset(
                            anchor.point.first.toFloat() + textOffset.x,
                            anchor.point.second.toFloat() + textOffset.y
                        )
                    )
                }
                val nodeRects = layoutResult.nodeLayoutsById.values
                    .filter { !it.isContainer }
                    .sortedBy { it.nodeId }
                    .map { Rect(it.globalX.toFloat(), it.globalY.toFloat(), (it.globalX + it.width).toFloat(), (it.globalY + it.height).toFloat()) }
                placeEdgeLabels(labels, nodeRects, 4.dp.toPx(), edgeTextDistance, avoidLabelOverlap)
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
    }
}
