/*
 * Copyright (C) 2026 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * How [CompoundGraphLayoutView] marks the places where two edge lines cross without joining
 * (see [CompoundGraphLayoutOptions.lineCrossings]).
 *
 * Of two crossing lines, the more horizontal one hops over the other; when both are equally steep, the edge
 * drawn later hops. Hops on one segment with less than three quarters of
 * [CompoundGraphLayoutOptions.lineCrossingSize] of straight line between them merge into one longer hop over all
 * those lines.
 */
enum class LineCrossingStyle {
    /** No mark: the lines cross as they are. */
    NONE,

    /** The hopping line makes a small semicircle over the other line; merged hops make a flat-topped arc. */
    ARC,

    /** The hopping line makes a small V over the other line; merged hops make a flat-topped V. */
    V,
}

/** Default for [CompoundGraphLayoutOptions.lineCrossingSize]. */
val DEFAULT_LINE_CROSSING_SIZE: Dp = 4.dp

/**
 * One hop on segment [segmentIndex] of a route (the segment from point [segmentIndex] to the next one), from
 * [start] to [end], both distances along that segment from its first point.
 */
internal data class LineHop(val segmentIndex: Int, val start: Double, val end: Double)

/** Where a line touches another one rather than crossing it: closer than this to an end of a segment. */
private const val TOUCH_DISTANCE = 0.5

/** Hops whose gap is smaller than this many hop sizes (half widths) merge into one. */
private const val MERGE_GAP_FACTOR = 0.75

/** Below this, two segments are parallel, and two steepness values are equal. */
private const val PARALLEL_EPS = 1e-9

private class CrossingSegment(val edgeIndex: Int, val segmentIndex: Int, val a: GraphPoint, val b: GraphPoint) {
    val length = sqrt((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))
    val minX = min(a.x, b.x)
    val maxX = max(a.x, b.x)
    val minY = min(a.y, b.y)
    val maxY = max(a.y, b.y)

    /** 0 for a horizontal segment, 1 for a vertical one. */
    val steepness = (b.y - a.y).absoluteValue / length
}

/**
 * The hops of the edges in [routes] where their lines cross, by edge id; edges without hops are left out.
 *
 * Only real crossings count: the crossing point must lie away from the ends of both segments, so a line that
 * ends on another (a bus branch, an edge ending on an edge) or touches it at a bend, and lines on top of each
 * other (a shared bus trunk), get no hop. Of two crossing segments the less steep one hops; when both are
 * equally steep, the one of the edge later in [drawOrder]. A hop is [hopSize] either side of the crossing; it is
 * left out where it would not fit on its segment, or where it would come within [endClearance] (distances from
 * the route's start and end, for example the lengths of its end symbols) of an end of its route. Hops on a
 * segment with a gap smaller than [MERGE_GAP_FACTOR] times [hopSize] merge into one.
 */
internal fun findLineHops(
    routes: Map<String, List<GraphPoint>>,
    drawOrder: List<String>,
    hopSize: Double,
    endClearance: Map<String, Pair<Double, Double>> = emptyMap(),
): Map<String, List<LineHop>> {
    if (0.0 >= hopSize) return emptyMap()
    val edgeIds = drawOrder.filter { 2 <= (routes[it]?.size ?: 0) }
    val segments = edgeIds.flatMapIndexed { edgeIndex, edgeId ->
        val route = routes.getValue(edgeId)
        (0 until route.lastIndex).map { CrossingSegment(edgeIndex, it, route[it], route[it + 1]) }
    }.filter { TOUCH_DISTANCE < it.length }.sortedBy { it.minX }

    val result = mutableMapOf<String, List<LineHop>>()
    crossingsOfHoppingSegments(segments).entries.groupBy { it.key.first }.forEach { (edgeIndex, bySegment) ->
        val edgeId = edgeIds[edgeIndex]
        val hops = hopsOfRoute(routes.getValue(edgeId), bySegment.associate { it.key.second to it.value }, hopSize, endClearance[edgeId] ?: (0.0 to 0.0))
        if (hops.isNotEmpty()) result[edgeId] = hops
    }
    return result
}

/**
 * For [segments] sorted by their smallest x: where each segment that hops crosses another one, as distances along it,
 * by (edge index, segment index).
 */
private fun crossingsOfHoppingSegments(segments: List<CrossingSegment>): Map<Pair<Int, Int>, List<Double>> {
    val crossings = mutableMapOf<Pair<Int, Int>, MutableList<Double>>()
    for (i in segments.indices) {
        val s = segments[i]
        // Only segments starting (in x) before this one ends can cross it.
        segments.subList(i + 1, segments.size).asSequence()
            .takeWhile { it.minX <= s.maxX }
            .filter { it.edgeIndex != s.edgeIndex && it.maxY >= s.minY && it.minY <= s.maxY }
            .forEach { o ->
                properCrossing(s, o)?.let { (alongS, alongO) ->
                    val sHops = when {
                        PARALLEL_EPS < (s.steepness - o.steepness).absoluteValue -> s.steepness < o.steepness
                        else -> s.edgeIndex > o.edgeIndex
                    }
                    val (hopper, along) = if (sHops) s to alongS else o to alongO
                    crossings.getOrPut(hopper.edgeIndex to hopper.segmentIndex) { mutableListOf() }.add(along)
                }
            }
    }
    return crossings
}

/**
 * The hops of one route, from where its segments cross others ([crossingsBySegment], distances along each segment):
 * those that fit on their segment and keep [clearance] (from the start, from the end) of the route's ends, merged
 * where close.
 */
private fun hopsOfRoute(route: List<GraphPoint>, crossingsBySegment: Map<Int, List<Double>>, hopSize: Double, clearance: Pair<Double, Double>): List<LineHop> {
    val segmentStarts = DoubleArray(route.size)
    for (k in 1 until route.size) segmentStarts[k] = segmentStarts[k - 1] + distance(route[k - 1], route[k])
    val routeLength = segmentStarts.last()
    return crossingsBySegment.keys.sorted().flatMap { segmentIndex ->
        val segmentStart = segmentStarts[segmentIndex]
        val segmentLength = segmentStarts[segmentIndex + 1] - segmentStart
        val fitting = crossingsBySegment.getValue(segmentIndex).sorted().filter { at ->
            hopSize <= at && segmentLength - hopSize >= at &&
                clearance.first <= segmentStart + at - hopSize &&
                routeLength - clearance.second >= segmentStart + at + hopSize
        }
        val merged = mutableListOf<LineHop>()
        fitting.forEach { at ->
            val last = merged.lastOrNull()
            if (null != last && MERGE_GAP_FACTOR * hopSize > (at - hopSize) - last.end) {
                merged[merged.lastIndex] = last.copy(end = at + hopSize)
            } else {
                merged += LineHop(segmentIndex, at - hopSize, at + hopSize)
            }
        }
        merged
    }
}

/** Distances along [s] and along [o] of the point where they cross, or null when they do not cross properly. */
private fun properCrossing(s: CrossingSegment, o: CrossingSegment): Pair<Double, Double>? {
    val dsx = s.b.x - s.a.x
    val dsy = s.b.y - s.a.y
    val dox = o.b.x - o.a.x
    val doy = o.b.y - o.a.y
    val denominator = dsx * doy - dsy * dox
    if (PARALLEL_EPS * s.length * o.length >= denominator.absoluteValue) return null
    val t = ((o.a.x - s.a.x) * doy - (o.a.y - s.a.y) * dox) / denominator
    val u = ((o.a.x - s.a.x) * dsy - (o.a.y - s.a.y) * dsx) / denominator
    val alongS = t * s.length
    val alongO = u * o.length
    val proper = TOUCH_DISTANCE < alongS && s.length - TOUCH_DISTANCE > alongS &&
        TOUCH_DISTANCE < alongO && o.length - TOUCH_DISTANCE > alongO
    return if (proper) alongS to alongO else null
}

private fun distance(a: GraphPoint, b: GraphPoint) = sqrt((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))

/**
 * The points where the lines of a bus really join: a bend of one of the bus's routes from which lines go out in
 * three or more directions (counting the lines of all routes of the bus), for example where a branch leaves the
 * bus line or the trunk meets it. [buses] holds the edge ids of each bus. Each point comes with the first edge of
 * its bus, whose line colour the dot takes.
 */
internal fun findBusJunctions(routes: Map<String, List<GraphPoint>>, buses: List<List<String>>): List<Pair<GraphPoint, String>> = buses.flatMap { busEdgeIds ->
    val busRoutes = busEdgeIds.mapNotNull { routes[it] }.filter { 2 <= it.size }
    val firstEdge = busEdgeIds.firstOrNull { 2 <= (routes[it]?.size ?: 0) }
    val segments = busRoutes.flatMap { route -> route.zipWithNext() }.filter { (a, b) -> TOUCH_DISTANCE < distance(a, b) }
    busRoutes.flatMap { route -> route.subList(1, route.lastIndex) }
        .distinctBy { it.x.roundToLong() to it.y.roundToLong() }
        .filter { JUNCTION_MIN_DIRECTIONS <= directionsFrom(it, segments).size }
        .mapNotNull { point -> firstEdge?.let { point to it } }
}

/** The directions in which lines of [segments] go out from [p]. */
private fun directionsFrom(p: GraphPoint, segments: List<Pair<GraphPoint, GraphPoint>>): Set<Long> {
    val directions = mutableSetOf<Long>()
    segments.forEach { (a, b) ->
        when {
            TOUCH_DISTANCE > distance(p, a) -> directions += directionKey(a, b)
            TOUCH_DISTANCE > distance(p, b) -> directions += directionKey(b, a)
            onSegment(p, a, b) -> {
                directions += directionKey(a, b)
                directions += directionKey(b, a)
            }
        }
    }
    return directions
}

/** Lines going out from a point in this many directions make it a junction. */
private const val JUNCTION_MIN_DIRECTIONS = 3

/** The direction from [from] to [to], to the nearest degree. */
private fun directionKey(from: GraphPoint, to: GraphPoint): Long =
    (atan2(to.y - from.y, to.x - from.x) * HALF_TURN_DEGREES / PI).roundToLong().mod(FULL_TURN_DEGREES.toLong())

/** Degrees in half a turn. */
internal const val HALF_TURN_DEGREES = 180f

/** Degrees in a full turn. */
internal const val FULL_TURN_DEGREES = 360f

private fun onSegment(p: GraphPoint, a: GraphPoint, b: GraphPoint): Boolean {
    val length = distance(a, b)
    val cross = ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / length
    val along = ((b.x - a.x) * (p.x - a.x) + (b.y - a.y) * (p.y - a.y)) / length
    return TOUCH_DISTANCE > cross.absoluteValue && 0.0 < along && length > along
}

/** The hops of each edge and the bus junction dots (each with the edge whose line colour it takes). */
internal class LineCrossingMarks(val hopsByEdgeId: Map<String, List<LineHop>>, val junctions: List<Pair<GraphPoint, String>>)

/**
 * Keeps the [LineCrossingMarks] of the routes drawn last. The routes are in layout space, so panning and zooming
 * draw the same routes again and reuse the marks; a new layout, a moved node or a frame of a relayout animation
 * computes them again.
 */
internal class LineCrossingCache {
    private var key: Any? = null
    private var value = LineCrossingMarks(emptyMap(), emptyList())

    /** The marks for these routes; [hopSize] 0 for no hops, [buses] empty for no junctions. */
    fun marks(
        drawRoutes: Map<String, List<GraphPoint>>,
        drawOrder: List<String>,
        hopSize: Double,
        endClearance: (String) -> Pair<Double, Double>,
        buses: List<List<String>>,
    ): LineCrossingMarks {
        if (0.0 >= hopSize && buses.isEmpty()) return LineCrossingMarks(emptyMap(), emptyList())
        val clearance = if (0.0 >= hopSize) emptyMap() else drawOrder.associateWith(endClearance)
        val newKey = listOf(drawRoutes, drawOrder, hopSize, clearance, buses)
        if (newKey != key) {
            value = LineCrossingMarks(
                hopsByEdgeId = findLineHops(drawRoutes, drawOrder, hopSize, clearance),
                junctions = findBusJunctions(drawRoutes, buses),
            )
            key = newKey
        }
        return value
    }
}
