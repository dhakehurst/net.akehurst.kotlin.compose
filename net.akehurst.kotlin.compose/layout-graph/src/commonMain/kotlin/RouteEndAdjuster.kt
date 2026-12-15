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
import kotlin.math.min

private typealias EndRect = OrthogonalEdgeRouter.Rect
private typealias EndJob = OrthogonalEdgeRouter.Job

private const val END_EPS = 1e-6

/** The directions as [OrthogonalEdgeRouter] numbers them. */
private const val DIR_RIGHT = 0
private const val DIR_DOWN = 1
private const val DIR_LEFT = 2
private const val DIR_UP = 3

/** A node side shorter than this many times the router's margin always has its forks split (see [RouteEndAdjuster.splitForks]). */
private const val SMALL_SIDE_MARGINS = 4.0

/** How far, in router margins, around the old route and its ends a split route is searched for. */
private const val SPLIT_REGION_MARGINS = 4.0

/**
 * How many times the states of an edge's first search its split search may take (see [RouteEndAdjuster.splitForks]):
 * a safety bound for large diagrams, well above what a fixed side needs (a few times the first search).
 */
private const val SPLIT_POLL_FACTOR = 10

/**
 * The fewest states a split search may always take (see [RouteEndAdjuster.splitForks]), so that an edge whose first
 * search was very short still gets a fair search for its split; a search of this size costs well under a millisecond.
 */
private const val SPLIT_MIN_POLLS = 1000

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

/**
 * [end] as part of a fork (see [RouteEndAdjuster.splitForks]), when it runs straight out of its node for more than
 * twice [margin] before it turns, and its node side is small or its other end lies beyond the side it turns towards;
 * else null.
 */
private fun forkEnd(end: FreeEnd, margin: Double): ForkEnd? {
    val pts = end.points
    val out = directionOf(pts[0], pts[1])
    val turn = directionOf(pts[1], pts[2])
    if (null == out || null == turn) return null
    val r = end.rect
    val sideLength = if (0 == out % 2) r.bottom - r.top else r.right - r.left
    val runsTogether = abs(pts[1].x - pts[0].x) + abs(pts[1].y - pts[0].y) > 2 * margin + END_EPS
    val small = sideLength < SMALL_SIDE_MARGINS * margin
    return ForkEnd(end, out, turn).takeIf { runsTogether && (small || faces(r, sideOf(turn), end.other)) }
}

/**
 * [job] (of [router]) searching only near its [old] route and its ends (within [SPLIT_REGION_MARGINS] margins), with only the
 * nodes and container bands there: a split route costs at most one bend more than the old one, so it stays close,
 * and the search is much smaller.
 */
private fun nearOldRoute(router: OrthogonalEdgeRouter, job: EndJob, old: List<GraphPoint>): EndJob {
    val region = router.boundsOf(old, job.source, job.target).inflate(SPLIT_REGION_MARGINS * router.margin)
    fun meets(r: EndRect) = r.left < region.right && region.left < r.right && r.top < region.bottom && region.top < r.bottom
    val confine = job.confine?.let { c ->
        EndRect(max(c.left, region.left), max(c.top, region.top), min(c.right, region.right), min(c.bottom, region.bottom))
    } ?: region
    return job.copy(obstacles = job.obstacles.filter { meets(it) }, bands = job.bands.filter { meets(it.first) }, confine = confine)
}

/** The free ends of [job]'s [route], and those in [preAnchored] (by edge id and at source), source first. */
private fun movableEnds(job: EndJob, route: List<GraphPoint>, preAnchored: Set<Pair<String, Boolean>>): List<FreeEnd> = listOfNotNull(
    FreeEnd(job, true, route).takeIf { null == job.sourceDir || (job.edge.id to true) in preAnchored },
    FreeEnd(job, false, route.asReversed()).takeIf { null == job.targetDir || (job.edge.id to false) in preAnchored }
)

/** A free end that leaves its node in direction [out] and turns to [turn]. */
private class ForkEnd(val end: FreeEnd, val out: Int, val turn: Int)

/**
 * Changes to the ends of [router]'s routes after the first searches: forks at small nodes are split ([splitForks]),
 * and ends are kept clear of [fixed] lines ([anchorClearOfFixed], [clearFixedEnds]).
 */
internal class RouteEndAdjuster(private val router: OrthogonalEdgeRouter, private val fixed: FixedLines) {

    /** The ends ([Edge id][RouterEdge.id], at source) that [anchorClearOfFixed] anchored: [splitForks] may still move them. */
    private val preAnchored = mutableSetOf<Pair<String, Boolean>>()

    /**
     * Edges that leave (or enter) a node at the same point and run along the same line, then turn opposite
     * ways, are a fork: their lines lie on top of each other until they part, or run close beside each other once
     * spread. Each such edge is routed again out of the side it turns towards, so the edges part at the node (clear of
     * fixed lines that meet that side, see [splitEnd]); ends that [anchorClearOfFixed] anchored count as free. This is
     * done when the side is shorter than [SMALL_SIDE_MARGINS] times the margin, or when the edge's other end lies
     * wholly beyond the side it turns towards (at any size of node); the edges run together when their first piece is
     * longer than twice the margin. The new route is taken when it costs at most one bend more and crosses no more
     * edges (it is searched for only near the old route, see [nearOldRoute], and takes at most [SPLIT_POLL_FACTOR]
     * times the states of the edge's first search, [pollsById], or [SPLIT_MIN_POLLS] if that is more; a search that
     * needs more keeps the old route); its job
     * then replaces the old one in [jobs] and [keepOutById], so later steps keep the split. Ends with a fixed side (anchors, ports) and edges to a
     * node inside the other keep theirs.
     */
    fun splitForks(
        jobs: MutableList<EndJob>,
        routes: MutableMap<String, List<GraphPoint>>,
        scratch: OrthogonalEdgeRouter.SearchScratch,
        keepOutById: MutableMap<String, OrthogonalEdgeRouter.KeepOut>,
        pollsById: Map<String, Int>
    ) {
        val split = forkSplits(jobs, routes)
        if (split.isEmpty()) return
        // Each route's segments with their bounding box, kept up to date as routes change.
        val segmentsById = routes.mapValuesTo(mutableMapOf()) { (_, r) -> router.boxedSegments(r) }
        fun othersNear(id: String, region: EndRect) = segmentsById.asSequence()
            .filter { (other, _) -> other != id }
            .flatMap { (_, segments) -> segments.asSequence() }
            .filter { (box, _) -> box.left <= region.right && region.left <= box.right && box.top <= region.bottom && region.top <= box.bottom }
            .map { (_, segment) -> segment }
            .toList()
        split.keys.sorted().forEach { id ->
            val old = routes.getValue(id)
            val job = split.getValue(id)
            // The search is kept small by its region (near the old route). A fixed side can take a few times the states
            // of the first search, which was free to leave either way, so the limit on its states is only a safety bound.
            scratch.pollLimit = maxOf(SPLIT_POLL_FACTOR * (pollsById[id] ?: 0), SPLIT_MIN_POLLS)
            val new = router.findPath(nearOldRoute(router, job, old), scratch, emptyList())
            scratch.pollLimit = Int.MAX_VALUE
            val cheapEnough = 2 <= new.size && routeCost(new) <= routeCost(old) + router.bendCost + END_EPS
            val others = if (cheapEnough) othersNear(id, router.boundsOf(old + new)) else emptyList()
            if (cheapEnough && router.crossingCount(new, others) <= router.crossingCount(old, others)) {
                routes[id] = new
                segmentsById[id] = router.boxedSegments(new)
                // Later steps (clearFixedEnds) see the split end as fixed, so they keep it.
                jobs[jobs.indexOfFirst { it.edge.id == id }] = job
                keepOutById[id] = router.keepOutOf(job)
            }
        }
    }

    /**
     * The jobs, by edge id, that split the forks among [routes] (see [splitForks]): each end that turns opposite to
     * another at the same point leaves through the side it turns towards.
     */
    private fun forkSplits(jobs: List<EndJob>, routes: Map<String, List<GraphPoint>>): Map<String, EndJob> {
        val endsByPoint = jobs.filter { !it.nested }
            .flatMap { job -> routes[job.edge.id]?.takeIf { 3 <= it.size }?.let { movableEnds(job, it, preAnchored) }.orEmpty() }
            .mapNotNull { forkEnd(it, router.margin) }
            .groupBy { it.end.nodeId to it.end.points[0] }
        val split = mutableMapOf<String, EndJob>()
        endsByPoint.keys.sortedWith(compareBy({ it.first }, { it.second.x }, { it.second.y })).forEach { key ->
            val ends = endsByPoint.getValue(key)
            fun opposed(e: ForkEnd, o: ForkEnd) = o.end.job !== e.end.job && o.out == e.out && o.turn == (e.turn + 2) % OrthogonalEdgeRouter.DIRECTIONS
            ends.filter { e -> ends.any { o -> opposed(e, o) } }.forEach { e ->
                val id = e.end.job.edge.id
                val base = split[id] ?: e.end.job
                splitEnd(base, e)?.let { split[id] = it }
            }
        }
        return split
    }

    /**
     * [job] with [fork]'s end leaving through the side it turns towards: anywhere on it, or, where fixed lines meet
     * that side, at the place nearest its middle that is clear of them (null when there is none).
     */
    private fun splitEnd(job: EndJob, fork: ForkEnd): EndJob? {
        val end = fork.end
        val side = sideOf(fork.turn)
        val fixedEnds = fixed.endsByNodeId[end.nodeId].orEmpty().filter { it.side == side }
        val anchor = if (fixedEnds.isEmpty()) {
            null
        } else {
            val middle = router.sideMiddle(end.rect, fork.turn)
            clearAlong(end.rect, side, middle, fixedEnds, end.width)?.let { EdgeEndAnchor(it, side) } ?: return null
        }
        return if (end.atSource) {
            job.copy(edge = job.edge.copy(sourceAnchor = anchor), sourceDir = fork.turn)
        } else {
            job.copy(edge = job.edge.copy(targetAnchor = anchor), targetDir = fork.turn)
        }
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
        if (null == job.sourceDir && null != result.sourceDir) preAnchored.add(job.edge.id to true)
        if (null == job.targetDir && null != result.targetDir) preAnchored.add(job.edge.id to false)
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

/** The side of a node that faces direction [dir] (as [directionOf] numbers them). */
private fun sideOf(dir: Int): BorderSide = when (dir) {
    DIR_RIGHT -> BorderSide.RIGHT
    DIR_DOWN -> BorderSide.BOTTOM
    DIR_LEFT -> BorderSide.LEFT
    else -> BorderSide.TOP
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
