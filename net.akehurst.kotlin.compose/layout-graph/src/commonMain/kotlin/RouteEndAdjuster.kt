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

import kotlin.math.abs
import kotlin.math.max

private typealias EndRect = OrthogonalEdgeRouter.Rect
private typealias EndJob = OrthogonalEdgeRouter.Job

private const val END_EPS = 1e-6

/** The directions as [OrthogonalEdgeRouter] numbers them. */
private const val DIR_RIGHT = 0
private const val DIR_DOWN = 1
private const val DIR_LEFT = 2
private const val DIR_UP = 3

/** A node side shorter than this many times the router's margin is too short to spread a fork's ends (see [RouteEndAdjuster.splitForks]). */
private const val SMALL_SIDE_MARGINS = 4.0

/** An end of a route that leaves its node free (no anchor, not a port): the end, its first point and its node. */
private class FreeEnd(val job: EndJob, val atSource: Boolean, val points: List<GraphPoint>) {
    val nodeId get() = if (atSource) job.edge.sourceId else job.edge.targetId
    val rect get() = if (atSource) job.source else job.target
    val other get() = if (atSource) job.target else job.source
    val width get() = if (atSource) job.edge.sourceEndWidth else job.edge.targetEndWidth
}

/** The free ends of [job]'s [route], source first: those with no fixed direction. */
private fun freeEnds(job: EndJob, route: List<GraphPoint>): List<FreeEnd> = listOfNotNull(
    FreeEnd(job, true, route).takeIf { null == job.sourceDir },
    FreeEnd(job, false, route.asReversed()).takeIf { null == job.targetDir }
)

/** A free end that leaves its node in direction [out] and turns to [turn]. */
private class ForkEnd(val end: FreeEnd, val out: Int, val turn: Int)

/**
 * Changes to the ends of [router]'s routes after the first searches: forks at small nodes are split ([splitForks]),
 * and ends are kept clear of [fixed] lines ([anchorClearOfFixed], [clearFixedEnds]).
 */
internal class RouteEndAdjuster(private val router: OrthogonalEdgeRouter, private val fixed: FixedLines) {

    /**
     * Edges that leave (or enter) a small node at the same point and run along the same line, then turn opposite
     * ways, are a fork: their lines lie on top of each other until they part, and the side is too short to spread
     * them. Each such edge is routed again out of the side it turns towards, so the edges part at the node. A node is
     * small when the side is shorter than [SMALL_SIDE_MARGINS] times the margin; the edges run together when their
     * first piece is longer than twice the margin. The new route is taken when it costs at most one bend more and
     * crosses no more edges. Ends with a fixed side (anchors, ports) and edges to a node inside the other keep theirs.
     */
    fun splitForks(jobs: List<EndJob>, routes: MutableMap<String, List<GraphPoint>>, scratch: OrthogonalEdgeRouter.SearchScratch) {
        val endsByPoint = jobs.filter { !it.nested }
            .flatMap { job -> routes[job.edge.id]?.takeIf { 3 <= it.size }?.let { freeEnds(job, it) }.orEmpty() }
            .mapNotNull { forkEnd(it) }
            .groupBy { it.end.nodeId to it.end.points[0] }
        val split = mutableMapOf<String, EndJob>()
        endsByPoint.keys.sortedWith(compareBy({ it.first }, { it.second.x }, { it.second.y })).forEach { key ->
            val ends = endsByPoint.getValue(key)
            fun opposed(e: ForkEnd, o: ForkEnd) = o.end.job !== e.end.job && o.out == e.out && o.turn == (e.turn + 2) % OrthogonalEdgeRouter.DIRECTIONS
            ends.filter { e -> ends.any { o -> opposed(e, o) } }.forEach { e ->
                val id = e.end.job.edge.id
                val base = split[id] ?: e.end.job
                split[id] = if (e.end.atSource) base.copy(sourceDir = e.turn) else base.copy(targetDir = e.turn)
            }
        }
        split.keys.sorted().forEach { id ->
            val old = routes.getValue(id)
            val new = router.findPath(split.getValue(id), scratch, emptyList())
            val others = routes.filterKeys { it != id }.values.flatMap { it.zipWithNext() }
            val cheapEnough = routeCost(new) <= routeCost(old) + router.bendCost + END_EPS
            if (2 <= new.size && cheapEnough && router.crossingCount(new, others) <= router.crossingCount(old, others)) {
                routes[id] = new
            }
        }
    }

    /** [end] as part of a fork, when it leaves a small node and runs straight for a while before it turns; else null. */
    private fun forkEnd(end: FreeEnd): ForkEnd? {
        val pts = end.points
        val out = directionOf(pts[0], pts[1])
        val turn = directionOf(pts[1], pts[2])
        if (null == out || null == turn) return null
        val r = end.rect
        val sideLength = if (0 == out % 2) r.bottom - r.top else r.right - r.left
        val runsTogether = abs(pts[1].x - pts[0].x) + abs(pts[1].y - pts[0].y) > 2 * router.margin + END_EPS
        return ForkEnd(end, out, turn).takeIf { sideLength < SMALL_SIDE_MARGINS * router.margin && runsTogether }
    }

    /**
     * [job] with its free ends anchored clear of the fixed lines where those take the middle of the side that faces
     * the other end, as [clearFixedEnds] would move them (straight across to the other end when it can), so most such
     * edges need one search, not two. Other jobs are returned as they are.
     */
    fun anchorClearOfFixed(job: EndJob): EndJob {
        if (fixed.endsByNodeId.isEmpty() || job.nested) return job
        var result = job
        listOf(true, false).forEach { atSource ->
            val end = freeEnds(result, emptyList()).firstOrNull { it.atSource == atSource }
            val fixedEnds = end?.let { fixed.endsByNodeId[it.nodeId] }
            val side = fixedEnds?.map { it.side }?.distinct()?.sortedBy { it.ordinal }?.firstOrNull { faces(end.rect, it, end.other) }
            if (null != end && null != side) {
                val middle = router.sideMiddle(end.rect, router.dirOf(side))
                val at = clearAlong(end.rect, side, middle, fixedEnds.filter { it.side == side }, end.width)
                if (null != at && !router.same(at, middle)) result = candidates(result, atSource, EdgeEndAnchor(at, side)).last()
            }
        }
        return result
    }

    /**
     * Keeps the free ends (no anchor, not a port) of [routes] clear of where fixed lines meet node sides. For each free
     * end next to a fixed end, or at a node whose fixed lines take the middle of a side that faces the other end while
     * the route ends on another side, the edge is also routed with that end on each such side the lines meet, at the
     * place nearest the side's middle that is at least the edge spacing, and half of both end symbols plus the end
     * symbol gap, from every fixed end there (see [clearAlong]); when the other end is free and faces that side, it
     * starts opposite, so the edge can run straight. Of these routes and the current one (unless its end is next to a
     * fixed end), the cheapest is taken. A search may take at most a few times the states of the edge's first search
     * ([pollsById]). An end with no clear place keeps its route.
     */
    fun clearFixedEnds(
        jobs: MutableList<EndJob>,
        routes: MutableMap<String, List<GraphPoint>>,
        scratch: OrthogonalEdgeRouter.SearchScratch,
        keepOutById: MutableMap<String, OrthogonalEdgeRouter.KeepOut>,
        pollsById: Map<String, Int>
    ) {
        if (fixed.endsByNodeId.isEmpty()) return
        jobs.indices.filter { !jobs[it].nested }.forEach { index ->
            listOf(true, false).forEach { atSource ->
                val job = jobs[index]
                val route = routes[job.edge.id]?.takeIf { 2 <= it.size }
                val end = route?.let { r -> freeEnds(job, r).firstOrNull { it.atSource == atSource } }
                val fixedEnds = end?.let { fixed.endsByNodeId[it.nodeId] }
                if (null != end && null != fixedEnds) {
                    scratch.pollLimit = OrthogonalEdgeRouter.REROUTE_POLL_FACTOR * (pollsById[job.edge.id] ?: 0) + OrthogonalEdgeRouter.REROUTE_POLL_FACTOR
                    val best = bestClearRoute(end, fixedEnds, scratch)
                    scratch.pollLimit = Int.MAX_VALUE
                    if (null != best && best.first != job) {
                        jobs[index] = best.first
                        routes[job.edge.id] = best.second
                        keepOutById[job.edge.id] = router.keepOutOf(best.first)
                    }
                }
            }
        }
    }

    /** The cheapest route for [end]'s edge with that end clear of [fixedEnds], with its job; null when there is none. */
    private fun bestClearRoute(end: FreeEnd, fixedEnds: List<FixedEnd>, scratch: OrthogonalEdgeRouter.SearchScratch): Pair<EndJob, List<GraphPoint>>? {
        val currentSide = sideLeft(end.rect, end.points[0], end.points[1])
        val currentClear = null == currentSide ||
            true == clearAlong(end.rect, currentSide, end.points[0], fixedEnds.filter { it.side == currentSide }, end.width)
                ?.let { router.same(it, end.points[0]) }
        val route = if (end.atSource) end.points else end.points.asReversed()
        var best: Pair<EndJob, List<GraphPoint>>? = if (currentClear) end.job to route else null
        // A clear end is only moved to a side the other end faces, where fixed lines take the middle (its route may
        // have gone round to avoid them).
        val sides = fixedEnds.map { it.side }.distinct().sortedBy { it.ordinal }
            .filter { !currentClear || (it != currentSide && faces(end.rect, it, end.other)) }
        sides.forEach { side ->
            val middle = router.sideMiddle(end.rect, router.dirOf(side))
            val at = clearAlong(end.rect, side, middle, fixedEnds.filter { it.side == side }, end.width)
            // A clear end whose route could have ended in the middle of this side, and did not, keeps its route.
            val found = at?.takeIf { !currentClear || !router.same(it, middle) }?.let { found(end, EdgeEndAnchor(it, side), scratch) }
            val current = best
            if (null != found && (null == current || routeCost(found.second) < routeCost(current.second) - END_EPS)) best = found
        }
        return best
    }

    /** The route for [end]'s edge with that end at [anchor]: straight across to the other end first, else any. */
    private fun found(end: FreeEnd, anchor: EdgeEndAnchor, scratch: OrthogonalEdgeRouter.SearchScratch): Pair<EndJob, List<GraphPoint>>? =
        candidates(end.job, end.atSource, anchor).asReversed().firstNotNullOfOrNull { candidate ->
            router.findPath(candidate, scratch, emptyList()).takeIf { 2 <= it.size }?.let { candidate to it }
        }

    /**
     * [job] with its source ([atSource]) or target end at [anchor]; and, when its other end is free and faces
     * [anchor]'s side from beyond it, also with that end opposite [anchor].
     */
    private fun candidates(job: EndJob, atSource: Boolean, anchor: EdgeEndAnchor): List<EndJob> {
        val one = anchored(job, atSource, anchor)
        val otherFree = null == (if (atSource) job.targetDir else job.sourceDir)
        val opposite = opposite(anchor, if (atSource) job.target else job.source)
        return if (otherFree && null != opposite) listOf(one, anchored(one, !atSource, opposite)) else listOf(one)
    }

    /** [job] with its source ([atSource]) or target end at [anchor], leaving through its side. */
    private fun anchored(job: EndJob, atSource: Boolean, anchor: EdgeEndAnchor): EndJob = if (atSource) {
        job.copy(edge = job.edge.copy(sourceAnchor = anchor), sourceDir = router.dirOf(anchor.side))
    } else {
        job.copy(edge = job.edge.copy(targetAnchor = anchor), targetDir = router.dirOf(anchor.side))
    }

    /**
     * The point on [side] of [r] nearest to [end] that is clear of [fixedEnds] (each by the edge spacing, and by half
     * of its symbol's width and of [width] plus the end symbol gap). [end] itself when it is clear; null when no point
     * on the side is.
     */
    private fun clearAlong(r: EndRect, side: BorderSide, end: GraphPoint, fixedEnds: List<FixedEnd>, width: Double): GraphPoint? {
        val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
        val spans = fixedEnds.map { f ->
            val along = if (horizontal) f.point.x else f.point.y
            val room = max(router.edgeSpacing, (f.symbolWidth + width) / 2.0 + router.endSymbolGap)
            (along - room) to (along + room)
        }
        val start = if (horizontal) end.x else end.y
        val range = if (horizontal) r.left to r.right else r.top to r.bottom
        val along = listOfNotNull(clearFrom(start, spans, range, true), clearFrom(start, spans, range, false)).minByOrNull { abs(it - start) }
        return along?.let { if (horizontal) GraphPoint(it, end.y) else GraphPoint(end.x, it) }
    }

    /** Length plus a bend cost per bend. */
    private fun routeCost(route: List<GraphPoint>): Double =
        route.zipWithNext { a, b -> abs(a.x - b.x) + abs(a.y - b.y) }.sum() + router.bendCost * max(0, route.size - 2)
}

/** Whether [other] lies wholly beyond [side] of [r]. */
private fun faces(r: EndRect, side: BorderSide, other: EndRect): Boolean = when (side) {
    BorderSide.TOP -> other.bottom <= r.top
    BorderSide.BOTTOM -> other.top >= r.bottom
    BorderSide.LEFT -> other.right <= r.left
    BorderSide.RIGHT -> other.left >= r.right
}

/** The point of [other] straight across from [anchor], on the side that faces it, when [other] lies beyond [anchor]'s side. */
private fun opposite(anchor: EdgeEndAnchor, other: EndRect): EdgeEndAnchor? {
    val p = anchor.point
    val acrossX = p.x > other.left && p.x < other.right
    val acrossY = p.y > other.top && p.y < other.bottom
    return when (anchor.side) {
        BorderSide.TOP -> EdgeEndAnchor(GraphPoint(p.x, other.bottom), BorderSide.BOTTOM).takeIf { acrossX && other.bottom < p.y }
        BorderSide.BOTTOM -> EdgeEndAnchor(GraphPoint(p.x, other.top), BorderSide.TOP).takeIf { acrossX && other.top > p.y }
        BorderSide.LEFT -> EdgeEndAnchor(GraphPoint(other.right, p.y), BorderSide.RIGHT).takeIf { acrossY && other.right < p.x }
        BorderSide.RIGHT -> EdgeEndAnchor(GraphPoint(other.left, p.y), BorderSide.LEFT).takeIf { acrossY && other.left > p.x }
    }
}

/**
 * The first place from [start], going up or down, that is in none of the open [spans], stepping past them one at a
 * time; null when it is not inside the open [range].
 */
private fun clearFrom(start: Double, spans: List<Pair<Double, Double>>, range: Pair<Double, Double>, up: Boolean): Double? {
    var a = start
    var blocking = spans.filter { a > it.first + END_EPS && a < it.second - END_EPS }
    var guard = 0
    while (blocking.isNotEmpty() && spans.size >= guard++) {
        a = if (up) blocking.maxOf { it.second } else blocking.minOf { it.first }
        blocking = spans.filter { a > it.first + END_EPS && a < it.second - END_EPS }
    }
    return a.takeIf { blocking.isEmpty() && it > range.first + END_EPS && it < range.second - END_EPS }
}

/** The direction (0 = +x, 1 = +y, 2 = -x, 3 = -y) from [a] to [b] when they differ along one axis only, else null. */
private fun directionOf(a: GraphPoint, b: GraphPoint): Int? {
    val horizontal = END_EPS > abs(a.y - b.y)
    val vertical = END_EPS > abs(a.x - b.x)
    return when {
        horizontal && b.x > a.x + END_EPS -> DIR_RIGHT
        vertical && b.y > a.y + END_EPS -> DIR_DOWN
        horizontal && b.x < a.x - END_EPS -> DIR_LEFT
        vertical && b.y < a.y - END_EPS -> DIR_UP
        else -> null
    }
}
