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
import kotlin.math.hypot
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
 * Whether a MIDDLE label of [size], centred on its line, fits on the segment [a]-[b]: wholly on the segment along it,
 * inside [area] (null: no limit) and over none of [blockers], keeping [gap] from them (across the line, or all round on
 * a slanted DIRECT segment, where places every [SLANTED_STEP] along it are tried).
 */
internal fun middleLabelFitsOnSegment(a: GraphPoint, b: GraphPoint, size: GraphSize, area: Rect?, blockers: List<Rect>, gap: Double): Boolean {
    val span = LabelSpan(a, b, size, gap)
    if (!span.straight) return slantedBoxes(a, b, size, gap).any { (null == area || it.insideOf(area)) && it.clearOf(blockers) }
    val lo = area?.let { max(span.lo, span.alongOf(it).first) } ?: span.lo
    val hi = area?.let { min(span.hi, span.alongOf(it).second) } ?: span.hi
    return (null == area || span.bandInside(area)) && hi - lo >= span.along - EPS &&
        hasFreeRun(lo, hi, span.along, blockers.filter { span.inBand(it) }.map { span.alongOf(it) })
}

/**
 * What a layout pass asks the next one to change: the smallest box of nodes ([minBoxSizesById]) and the smallest gap
 * between the nodes of graph levels ([minimumGapByGraphId]), for inside items and MIDDLE labels.
 */
internal data class LabelRoomDemand(val minBoxSizesById: Map<String, GraphSize> = emptyMap(), val minimumGapByGraphId: Map<String, Double> = emptyMap()) {
    val isEmpty get() = minBoxSizesById.isEmpty() && minimumGapByGraphId.isEmpty()
}

/** Distance (dp) between the places tried for a label on a slanted segment (a DIRECT edge). */
private const val SLANTED_STEP = 2.0

/**
 * The boxes, grown by [gap], of a label of [size] centred on the slanted segment [a]-[b] every [SLANTED_STEP] along
 * it, where the box's extent along the line lies on the segment.
 */
private fun slantedBoxes(a: GraphPoint, b: GraphPoint, size: GraphSize, gap: Double): List<Rect> {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val length = max(EPS, hypot(dx, dy))
    val halfAlong = (size.width * abs(dx) + size.height * abs(dy)) / length / 2.0
    val steps = ((length - 2.0 * halfAlong) / SLANTED_STEP).toInt()
    val boxes = (0..steps + 1).map { k ->
        val d = min(halfAlong + k * SLANTED_STEP, length - halfAlong)
        val cx = a.x + dx * d / length
        val cy = a.y + dy * d / length
        Rect(cx - size.width / 2.0 - gap, cy - size.height / 2.0 - gap, cx + size.width / 2.0 + gap, cy + size.height / 2.0 + gap)
    }
    return if (length < 2.0 * halfAlong - EPS) emptyList() else boxes
}

private fun Rect.insideOf(area: Rect) = left >= area.left - EPS && top >= area.top - EPS && right <= area.right + EPS && bottom <= area.bottom + EPS

private fun Rect.clearOf(blockers: List<Rect>) = blockers.none { r ->
    left < r.right - EPS && r.left < right - EPS && top < r.bottom - EPS && r.top < bottom - EPS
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
    // How much to grow for a box to be inside the area; null if growing does not help (above the area).
    fun growthFor(box: Rect): GraphSize? = if (box.top < area.top - EPS) {
        null
    } else {
        GraphSize(2.0 * max(0.0, max(area.left - box.left, box.right - area.right)), max(0.0, box.bottom - area.bottom))
    }
    return route.zipWithNext().mapNotNull { (a, b) ->
        if (!LabelSpan(a, b, size, gap).straight) {
            return@mapNotNull slantedBoxes(a, b, size, gap).filter { it.clearOf(blockers) }.mapNotNull { growthFor(it) }
                .minByOrNull { it.width + it.height }
        }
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
                val best = (1 until route.size - 2).filter { movable(route, it) }.mapNotNull { i ->
                    middleLabelShifts(route, i, size, area?.second, blockers, MIDDLE_LABEL_ROOM_GAP, maxShift).firstOrNull { d ->
                        val after = shifted(route, i, d)
                        keepsDirections(route, after, i) &&
                            middleLabelFitsOnSegment(after[i], after[i + 1], size, area?.second, blockers, MIDDLE_LABEL_ROOM_GAP) &&
                            keepsOut(keepOut, route, after, i - 1, i + 1, margin / 2.0) &&
                            others.none { o -> overlapsRoute(after, i - 1, i + 1, o) }
                    }?.let { i to it }
                }.minByOrNull { abs(it.second) }
                if (null != best) routes[edge.id] = shifted(route, best.first, best.second)
            }
        }
    }

    /**
     * Whether segment [i] of [route] can move across: it and both its neighbours are horizontal or vertical, and the
     * neighbours turn off it (so moving it keeps every segment straight).
     */
    private fun movable(route: List<GraphPoint>, i: Int): Boolean {
        fun direction(j: Int): Int {
            val a = route[j]
            val b = route[j + 1]
            val horizontal = EPS > abs(a.y - b.y) && EPS < abs(a.x - b.x)
            val vertical = EPS > abs(a.x - b.x) && EPS < abs(a.y - b.y)
            return when {
                horizontal -> 1
                vertical -> 2
                else -> 0
            }
        }
        val own = direction(i)
        val before = direction(i - 1)
        val after = direction(i + 1)
        return 0 != own && 0 != before && 0 != after && own != before && own != after
    }

    /**
     * Whether the neighbours of segment [i] in [after] run the same way as in [route] (a neighbour that turned round
     * would double back, and an end segment would enter its node from inside), and an end segment keeps at least
     * [margin] or its old length.
     */
    private fun keepsDirections(route: List<GraphPoint>, after: List<GraphPoint>, i: Int): Boolean = listOf(i - 1, i + 1).all { j ->
        val before = (route[j + 1].x - route[j].x) + (route[j + 1].y - route[j].y)
        val now = (after[j + 1].x - after[j].x) + (after[j + 1].y - after[j].y)
        val end = 0 == j || route.size - 2 == j
        0.0 < before * now && (!end || abs(now) >= min(abs(before), margin) - EPS)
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
