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

import net.akehurst.kotlin.compose.layout.graph.OrthogonalEdgeRouter.KeepOut
import net.akehurst.kotlin.compose.layout.graph.OrthogonalEdgeRouter.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.geometry.Rect as LabelRect

private const val EPS = 1e-6

/** Room (dp) the layout keeps between a MIDDLE label on its line and the nodes and container borders beside it. */
internal const val MIDDLE_LABEL_ROOM_GAP = 2.0

/** A horizontal or vertical segment as a MIDDLE label on it sees it: its line across, its extent along. */
private class LabelSpan(a: GraphPoint, b: GraphPoint, size: GraphSize, gap: Double) {
    val horizontal = EPS > abs(a.y - b.y)
    val straight = horizontal || EPS > abs(a.x - b.x)
    val along = if (horizontal) size.width else size.height
    val halfAcross = (if (horizontal) size.height else size.width) / 2.0 + gap
    val line = if (horizontal) a.y else a.x
    val lo = if (horizontal) min(a.x, b.x) else min(a.y, b.y)
    val hi = if (horizontal) max(a.x, b.x) else max(a.y, b.y)

    /** [r]'s extent across the line, then along it. */
    fun across(r: Rect) = if (horizontal) r.top to r.bottom else r.left to r.right
    fun alongOf(r: Rect) = if (horizontal) r.left to r.right else r.top to r.bottom

    /** Whether the label's band across the line stays inside [area]. */
    fun bandInside(area: Rect): Boolean {
        val (areaLo, areaHi) = across(area)
        return line - halfAcross >= areaLo - EPS && line + halfAcross <= areaHi + EPS
    }

    /** Whether [r] reaches into the label's band across the line. */
    fun inBand(r: Rect): Boolean {
        val (acrossLo, acrossHi) = across(r)
        return acrossHi > line - halfAcross + EPS && acrossLo < line + halfAcross - EPS
    }
}

/** Whether [lo]..[hi] has a run of at least [length] not covered by [covered] (pieces along it). */
private fun hasFreeRun(lo: Double, hi: Double, length: Double, covered: List<Pair<Double, Double>>): Boolean {
    var free = lo
    var found = false
    covered.sortedBy { it.first }.forEach { (s, e) ->
        if (!found && min(s, hi) - free >= length - EPS) found = true
        free = max(free, e)
    }
    return found || hi - free >= length - EPS
}

/**
 * Whether a MIDDLE label of [size], centred on its line, fits on the horizontal or vertical segment [a]-[b]: wholly
 * on the segment along it, inside [area] (null: no limit) and over none of [blockers], keeping [gap] from them across
 * the line.
 */
internal fun middleLabelFitsOnSegment(a: GraphPoint, b: GraphPoint, size: GraphSize, area: Rect?, blockers: List<Rect>, gap: Double): Boolean {
    val span = LabelSpan(a, b, size, gap)
    val lo = area?.let { max(span.lo, span.alongOf(it).first) } ?: span.lo
    val hi = area?.let { min(span.hi, span.alongOf(it).second) } ?: span.hi
    return span.straight && (null == area || span.bandInside(area)) && hi - lo >= span.along - EPS &&
        hasFreeRun(lo, hi, span.along, blockers.filter { span.inBand(it) }.map { span.alongOf(it) })
}

/** Whether a MIDDLE label of [size] fits on its line on some segment of [route] (see [middleLabelFitsOnSegment]). */
internal fun middleLabelFits(route: List<GraphPoint>, size: GraphSize, area: Rect?, blockers: List<Rect>, gap: Double): Boolean =
    route.zipWithNext().any { (a, b) -> middleLabelFitsOnSegment(a, b, size, area, blockers, gap) }

/**
 * How much the container whose child area is [area] must grow (width, height) for a MIDDLE label of [size] to fit on
 * its line on some segment of [route], or null when it fits already or growing does not help. Growing wider moves
 * the children right by half the growth (they are centred), so a label that sticks out to the left or right needs
 * twice that; growing taller adds room at the bottom only.
 */
internal fun middleLabelGrowth(route: List<GraphPoint>, size: GraphSize, area: Rect, blockers: List<Rect>, gap: Double): GraphSize? {
    if (middleLabelFits(route, size, area, blockers, gap)) return null
    return route.zipWithNext().mapNotNull { (a, b) ->
        if (!middleLabelFitsOnSegment(a, b, size, null, blockers, gap)) return@mapNotNull null
        if (EPS > abs(a.y - b.y)) {
            val half = size.height / 2.0 + gap
            // Above the child area: growing does not help.
            if (a.y - half < area.top - EPS) null else GraphSize(0.0, max(0.0, a.y + half - area.bottom))
        } else {
            val half = size.width / 2.0 + gap
            val stickOut = max(area.left - (a.x - half), (a.x + half) - area.right)
            GraphSize(2.0 * max(0.0, stickOut), 0.0)
        }
    }.filter { EPS < it.width || EPS < it.height }.minByOrNull { it.width + it.height }
}

/**
 * The shift across of segment [i] of [route] that gives a MIDDLE label of [size] room on it (see
 * [middleLabelFitsOnSegment]), nearest first: just clear of each blocker beside the segment and of the area's sides.
 * Shifts larger than [maxShift] are left out.
 */
internal fun middleLabelShifts(
    route: List<GraphPoint>,
    i: Int,
    size: GraphSize,
    area: Rect?,
    blockers: List<Rect>,
    gap: Double,
    maxShift: Double
): List<Double> {
    val span = LabelSpan(route[i], route[i + 1], size, gap)
    val lines = mutableListOf<Double>()
    blockers.forEach { r ->
        val (alongLo, alongHi) = span.alongOf(r)
        if (alongHi > span.lo + EPS && alongLo < span.hi - EPS) {
            val (acrossLo, acrossHi) = span.across(r)
            lines += acrossLo - span.halfAcross
            lines += acrossHi + span.halfAcross
        }
    }
    if (null != area) {
        val (areaLo, areaHi) = span.across(area)
        lines += areaLo + span.halfAcross
        lines += areaHi - span.halfAcross
    }
    return lines.map { it - span.line }.filter { EPS < abs(it) && maxShift >= abs(it) }.distinct().sortedBy { abs(it) }
}

/**
 * The container that holds an edge between [sourceId] and [targetId]: the end that holds the other one, else the
 * innermost container holding both; null at the top level. [containersOf] gives an end's containers, innermost first,
 * given the other end.
 */
internal fun edgeContainerId(sourceId: String, targetId: String, containersOf: (String, String) -> List<String>): String? {
    val ofSource = containersOf(sourceId, targetId)
    val ofTarget = containersOf(targetId, sourceId)
    return when {
        sourceId == targetId -> ofSource.firstOrNull()
        sourceId in ofTarget -> sourceId
        targetId in ofSource -> targetId
        else -> ofSource.firstOrNull { it in ofTarget }
    }
}

/**
 * The sizes in dp (rounded up to whole dp) of the MIDDLE labels of [placements], measured at [sizes] (px), when they go
 * on their line ([middleLabelPlacement]); otherwise none. A self loop's label, which goes beside the loop, is left out.
 */
internal fun middleLabelSizes(
    middleLabelPlacement: EdgeLabelPlacement,
    placements: List<EdgeTextPlacement>,
    sizes: List<Pair<Int, Int>>,
    density: Double,
    layoutResult: CompoundLayoutResult
): Map<String, GraphSize> {
    if (EdgeLabelPlacement.ON_LINE != middleLabelPlacement) return emptyMap()
    val result = mutableMapOf<String, GraphSize>()
    placements.forEachIndexed { i, p ->
        val selfLoop = layoutResult.edgeEndpointsByEdgeId[p.edgeId]?.let { (s, t) -> s == t } ?: false
        if (!p.isMissing && EdgeContentPosition.MIDDLE == p.position && !selfLoop) {
            val (w, h) = sizes[i]
            result[p.edgeId] = GraphSize(ceilDp(w / density), ceilDp(h / density))
        }
    }
    return result
}

/** The child area of the container holding [edgeId] in [layoutResult], where the edge's labels stay; null for none. */
internal fun labelAreaOf(layoutResult: CompoundLayoutResult, edgeId: String): LabelRect? = layoutResult.edgeAreaByEdgeId[edgeId]?.let {
    LabelRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
}

/**
 * Keeps room for MIDDLE labels on routes among [nodes] (see [RouterEdge.middleLabelSize]): moves a segment between two
 * bends of a route without room across, to the nearest place where the label has room and the route keeps out of the
 * nodes ([margin] / 2, as spreading does) and runs along no other route closer than [edgeSpacing].
 */
internal class MiddleLabelRoomMaker(private val nodes: List<RouterNode>, private val margin: Double, private val edgeSpacing: Double) {
    private val nodesById = nodes.associateBy { it.id }
    private val rectById = nodes.associate { it.id to Rect(it.x, it.y, it.x + it.width, it.y + it.height) }

    private fun ancestors(id: String): List<String> = generateSequence(nodesById[id]?.containerId) { nodesById[it]?.containerId }.toList()

    /** The containers of [id], innermost first; a border node whose edge goes inwards (to [otherId]) counts as inside its host. */
    private fun containersOf(id: String, otherId: String): List<String> {
        val host = nodesById[id]?.borderHostId
        val inward = null != host && (otherId == host || host in ancestors(otherId))
        return if (inward) listOf(host) + ancestors(host) else ancestors(id)
    }

    /** The container that holds [edge] (see [edgeContainerId]) with its child area; null at the top level. */
    private fun areaOf(edge: RouterEdge): Pair<String, Rect>? = edgeContainerId(edge.sourceId, edge.targetId, ::containersOf)
        ?.let { id -> nodesById[id]?.let { n -> id to n } }
        ?.let { (id, n) ->
            val outer = rectById.getValue(id)
            val i = n.childAreaInsets
            id to Rect(outer.left + i[0], outer.top + i[1], outer.right - i[2], outer.bottom - i[OrthogonalEdgeRouter.BOTTOM_INSET])
        }

    /** The nodes a MIDDLE label in the child area of [containerId] must not cover: all but it and its containers. */
    private fun blockers(containerId: String?): List<Rect> {
        val holders = if (null == containerId) emptySet() else (ancestors(containerId) + containerId).toSet()
        return nodes.filter { it.id !in holders }.sortedBy { it.id }.map { rectById.getValue(it.id) }
    }

    /** Changes [routes] of [edges] with a [RouterEdge.middleLabelSize] that have no room for the label. */
    fun make(edges: List<RouterEdge>, routes: MutableMap<String, List<GraphPoint>>, keepOutById: Map<String, KeepOut>) {
        edges.filter { null != it.middleLabelSize }.forEach { edge ->
            val size = edge.middleLabelSize ?: return@forEach
            val route = routes[edge.id]?.takeIf { 4 <= it.size } ?: return@forEach
            val keepOut = keepOutById[edge.id] ?: return@forEach
            val area = areaOf(edge)
            val blockers = blockers(area?.first)
            if (!middleLabelFits(route, size, area?.second, blockers, MIDDLE_LABEL_ROOM_GAP)) {
                val others = routes.filterKeys { it != edge.id }.values
                val maxShift = 2.0 * max(size.width, size.height) + margin
                val best = (1 until route.size - 2).mapNotNull { i ->
                    middleLabelShifts(route, i, size, area?.second, blockers, MIDDLE_LABEL_ROOM_GAP, maxShift).firstOrNull { d ->
                        val after = shifted(route, i, d)
                        middleLabelFitsOnSegment(after[i], after[i + 1], size, area?.second, blockers, MIDDLE_LABEL_ROOM_GAP) &&
                            keepsOut(keepOut, route, after, i - 1, i + 1) &&
                            others.none { o -> overlapsRoute(after, i - 1, i + 1, o) }
                    }?.let { i to it }
                }.minByOrNull { abs(it.second) }
                if (null != best) routes[edge.id] = shifted(route, best.first, best.second)
            }
        }
    }

    /** [route] with segment [i] moved across by [d]. */
    private fun shifted(route: List<GraphPoint>, i: Int, d: Double): List<GraphPoint> {
        val horizontal = EPS > abs(route[i].y - route[i + 1].y)
        return route.mapIndexed { j, p ->
            when {
                j != i && j != i + 1 -> p
                horizontal -> GraphPoint(p.x, p.y + d)
                else -> GraphPoint(p.x + d, p.y)
            }
        }
    }

    /** Whether segments [from] to [to] of [route] run along a segment of [other], closer than [edgeSpacing]. */
    private fun overlapsRoute(route: List<GraphPoint>, from: Int, to: Int, other: List<GraphPoint>): Boolean = (from..to).any { j ->
        val a = route[j]
        val b = route[j + 1]
        val horizontal = EPS > abs(a.y - b.y)
        other.zipWithNext().any { (c, d) ->
            val across = if (horizontal) abs(a.y - c.y) else abs(a.x - c.x)
            val shared = if (horizontal) {
                min(max(a.x, b.x), max(c.x, d.x)) - max(min(a.x, b.x), min(c.x, d.x))
            } else {
                min(max(a.y, b.y), max(c.y, d.y)) - max(min(a.y, b.y), min(c.y, d.y))
            }
            horizontal == (EPS > abs(c.y - d.y)) && edgeSpacing > across + EPS && EPS < shared
        }
    }
}
