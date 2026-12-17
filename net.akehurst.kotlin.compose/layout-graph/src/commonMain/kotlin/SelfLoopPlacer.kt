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

private typealias LoopRect = OrthogonalEdgeRouter.Rect

/** Sides tried for self loops, in order of preference when they are equally free. */
private val LOOP_SIDES = listOf(BorderSide.RIGHT, BorderSide.LEFT, BorderSide.BOTTOM, BorderSide.TOP)

/** The points of a self loop: out of a side, along it and back in. */
private const val LOOP_POINTS = 4

private const val LOOP_EPS = 1e-6

/** How many edge spacings deeper a loop may go to keep clear of other loops and of routes running beside it. */
private const val MAX_LOOP_BUMPS = 8

/** Largest part of half a side that the ends of a self loop may span. */
private const val LOOP_MAX_SPAN = 0.8

/** How many ends of the [others] edges' [routes], and of [fixedEnds], meet each node side. */
private fun endsByNodeSide(
    others: List<RouterEdge>,
    routes: Map<String, List<GraphPoint>>,
    rectById: Map<String, LoopRect>,
    fixedEnds: List<Pair<String, BorderSide>>
): Map<Pair<String, BorderSide>, Int> {
    val result = mutableMapOf<Pair<String, BorderSide>, Int>()
    fun count(key: Pair<String, BorderSide>) {
        result[key] = (result[key] ?: 0) + 1
    }
    fixedEnds.forEach(::count)
    others.forEach { e ->
        val r = routes[e.id]?.takeIf { 2 <= it.size } ?: return@forEach
        rectById[e.sourceId]?.let { sideLeft(it, r.first(), r[1]) }?.let { count(e.sourceId to it) }
        rectById[e.targetId]?.let { sideLeft(it, r.last(), r[r.size - 2]) }?.let { count(e.targetId to it) }
    }
    return result
}

/**
 * Places self loops (edges whose source and target are the same node): each is a small rectangular loop out of one
 * side of its node and back into it. The side is one that has room for the loops (no other node within them), then
 * one that the fewest other routes pass through, then the one with the fewest other edge ends; on ties right, left,
 * bottom, top. A loop on a port uses the port's outward side, the only side an edge may leave a port through
 * (formal spec part 1, H12). Several loops on one node nest, each [edgeSpacing]
 * further out and wider than the one inside it; a loop whose middle segment would run closer than [edgeSpacing] beside
 * another route goes out further, a few edge spacings at most, where that keeps it clear of other nodes.
 */
internal class SelfLoopPlacer(private val margin: Double, private val edgeSpacing: Double) {

    /**
     * Routes for [loops], given the [routes] of the [others] edges (their ends, and [fixedEnds], count against a side). [rectById]
     * holds every node; [related] says whether a node is the loop's node, contains it or is inside it, and so is no
     * obstacle to its loops; [holders] gives the boxes of the containers a node is inside, which its loops stay in;
     * [fixedSide] gives the side a node's loops must use (a port's outward side), or null to choose one.
     */
    fun place(
        loops: List<RouterEdge>,
        others: List<RouterEdge>,
        routes: Map<String, List<GraphPoint>>,
        rectById: Map<String, LoopRect>,
        related: (loopNodeId: String, otherNodeId: String) -> Boolean,
        /** Other lines' ends at node sides (for example buses'), by node id and side, one entry per end. */
        fixedEnds: List<Pair<String, BorderSide>> = emptyList(),
        holders: (loopNodeId: String) -> List<LoopRect> = { emptyList() },
        fixedSide: (loopNodeId: String) -> BorderSide? = { null }
    ): Map<String, List<GraphPoint>> {
        if (loops.isEmpty()) return emptyMap()
        val endsByNodeSide = endsByNodeSide(others, routes, rectById, fixedEnds)
        val passing = others.mapNotNull { e -> routes[e.id]?.takeIf { 2 <= it.size }?.let { e to it.zipWithNext() } }
        val result = mutableMapOf<String, List<GraphPoint>>()
        val loopsByNode = loops.filter { it.sourceId == it.targetId }.groupBy { it.sourceId }
        loopsByNode.keys.sorted().forEach { nodeId ->
            val onNode = loopsByNode.getValue(nodeId)
            val r = rectById[nodeId] ?: return@forEach
            val sorted = onNode.sortedBy { it.id }
            val obstacles = rectById.entries.filter { (id, _) -> !related(nodeId, id) }.map { it.value }
            val containers = holders(nodeId)
            val side = fixedSide(nodeId) ?: LOOP_SIDES.sortedWith(
                compareBy(
                    { side -> hardProblems(r, side, sorted.size, obstacles, containers) },
                    { side -> routesThrough(loopArea(r, side, sorted.size), nodeId, passing) },
                    { side -> endsByNodeSide[nodeId to side] ?: 0 }
                )
            ).first()
            val segments = passing.flatMap { it.second }
            val levels = clearLevels(sorted.size, segments, edgeSpacing, { j -> 0 < hardProblems(r, side, j + 1, obstacles, containers) }) { j ->
                loop(r, side, j)
            }
            sorted.forEachIndexed { i, e -> result[e.id] = loop(r, side, levels[i]) }
        }
        return result
    }

    /**
     * How many of the two hard limits the [n] loops on [side] of [r] break: running through or near one of the
     * [obstacles], and coming out of one of the [containers] the node is inside.
     */
    private fun hardProblems(r: LoopRect, side: BorderSide, n: Int, obstacles: List<LoopRect>, containers: List<LoopRect>): Int {
        val area = loopArea(r, side, n)
        val outer = loop(r, side, n - 1)
        val nearObstacle = obstacles.any { o -> overlaps(area, o) }
        val outside = containers.any { c -> outer.any { p -> p.x < c.left || p.x > c.right || p.y < c.top || p.y > c.bottom } }
        return (if (nearObstacle) 1 else 0) + (if (outside) 1 else 0)
    }

    /**
     * Whether [route] is still a loop out of one side of [r] and back, with its ends at least [edgeSpacing] apart
     * (spreading the routes moves loop ends, and can move them onto each other).
     */
    fun isLoopOn(route: List<GraphPoint>?, r: LoopRect): Boolean {
        if (null == route || LOOP_POINTS != route.size) return false
        val first = route.first()
        val out = route[1]
        val back = route[2]
        val last = route.last()
        val side = sideLeft(r, first, out)
        val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
        val apart = if (horizontal) abs(first.x - last.x) else abs(first.y - last.y)
        return null != side && side == sideLeft(r, last, back) && edgeSpacing <= apart + LOOP_EPS
    }

    /** How far [count] loops on one side of a node reach out from it, with [margin] / 2 beyond them (as [place] checks). */
    fun room(count: Int): Double = if (0 >= count) 0.0 else depth(count - 1) + margin / 2.0

    /** How far the [k]th loop on a side goes out from it. */
    private fun depth(k: Int) = 2 * margin + k * edgeSpacing

    /** Half the distance between the two ends of the [k]th loop on [side] of [r]. */
    private fun halfSpan(r: LoopRect, side: BorderSide, k: Int): Double {
        val half = if (BorderSide.LEFT == side || BorderSide.RIGHT == side) (r.bottom - r.top) / 2.0 else (r.right - r.left) / 2.0
        return min(LOOP_MAX_SPAN * half, max(edgeSpacing, half / 2.0) + k * edgeSpacing / 2.0)
    }

    /** The area the [n] loops on [side] of [r] take, with [margin] / 2 around them. */
    private fun loopArea(r: LoopRect, side: BorderSide, n: Int): LoopRect {
        val pts = loop(r, side, n - 1)
        val m = margin / 2.0
        return LoopRect(pts.minOf { it.x } - m, pts.minOf { it.y } - m, pts.maxOf { it.x } + m, pts.maxOf { it.y } + m)
    }

    /**
     * How many of the [passing] routes go through [area], leaving out those with an end on [nodeId] (they count as
     * ends on its sides instead).
     */
    private fun routesThrough(area: LoopRect, nodeId: String, passing: List<Pair<RouterEdge, List<Pair<GraphPoint, GraphPoint>>>>): Int =
        passing.count { (e, segments) ->
            nodeId != e.sourceId && nodeId != e.targetId && segments.any { (a, b) -> overlaps(area, segmentBox(a, b)) }
        }

    /** The box of the segment from [a] to [b] (a line, so zero wide or high). */
    private fun segmentBox(a: GraphPoint, b: GraphPoint) = LoopRect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))

    private fun overlaps(a: LoopRect, b: LoopRect) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    /** The [k]th loop on [side] of [r]: out of the side, along it and back in, from source end to target end. */
    fun loop(r: LoopRect, side: BorderSide, k: Int): List<GraphPoint> {
        val d = depth(k)
        val a = halfSpan(r, side, k)
        val x = r.cx
        val y = r.cy
        val b = r.bottom
        return when (side) {
            BorderSide.RIGHT -> listOf(GraphPoint(r.right, y - a), GraphPoint(r.right + d, y - a), GraphPoint(r.right + d, y + a), GraphPoint(r.right, y + a))
            BorderSide.LEFT -> listOf(GraphPoint(r.left, y + a), GraphPoint(r.left - d, y + a), GraphPoint(r.left - d, y - a), GraphPoint(r.left, y - a))
            BorderSide.BOTTOM -> listOf(GraphPoint(x + a, b), GraphPoint(x + a, b + d), GraphPoint(x - a, b + d), GraphPoint(x - a, b))
            BorderSide.TOP -> listOf(GraphPoint(x - a, r.top), GraphPoint(x - a, r.top - d), GraphPoint(x + a, r.top - d), GraphPoint(x + a, r.top))
        }
    }
}

/**
 * Places edges between a port and its owner, which are drawn like self loops (part 1 H14), the same size as
 * [SelfLoopPlacer]'s loops.
 */
internal class PortLoopPlacer(private val margin: Double, private val edgeSpacing: Double) {

    /**
     * Routes for the [edges] between a port and its owner, drawn like self loops ([portLoop]), several between the
     * same two nesting outwards, clear of the other ports on the port's side and of the ends of the [routes] drawn
     * already on that side of the owner.
     */
    fun loops(
        edges: List<RouterEdge>,
        nodesById: Map<String, RouterNode>,
        rectById: Map<String, LoopRect>,
        routes: Map<String, List<GraphPoint>>,
        /** Which of the [routes] are loops (self loops placed already); only those count as loops beside a new one. */
        loopIds: Set<String> = routes.keys
    ): Map<String, List<GraphPoint>> {
        val result = mutableMapOf<String, List<GraphPoint>>()
        edges.groupBy { setOf(it.sourceId, it.targetId) }.values.forEach { group ->
            group.sortedBy { it.id }.forEachIndexed { k, edge ->
                val fromPort = edge.targetId == nodesById[edge.sourceId]?.borderHostId
                val port = nodesById.getValue(if (fromPort) edge.sourceId else edge.targetId)
                val side = port.borderSide
                val portRect = rectById[port.id]
                val ownerRect = port.borderHostId?.let { rectById[it] }
                if (null != side && null != portRect && null != ownerRect) {
                    val neighbours = nodesById.values
                        .filter { port.id != it.id && port.borderHostId == it.borderHostId && side == it.borderSide }
                        .mapNotNull { rectById[it.id] }
                    val taken = (routes.values + result.values).flatMap { listOf(it.first(), it.last()) }
                        .mapNotNull { alongSide(it, ownerRect, side) }
                    val ownerPorts = nodesById.values.filter { port.borderHostId == it.borderHostId }.mapNotNull { rectById[it.id] }
                    val loopsOnSide = loopsOn(ownerRect, side, ownerPorts, routes.filterKeys { it in loopIds }.values + result.values)
                    val route = clearOf(loopsOnSide) { extra -> portLoop(portRect, ownerRect, side, k, neighbours, taken, extra) }
                    result[edge.id] = if (fromPort) route else route.reversed()
                }
            }
        }
        return result
    }

    /**
     * The first of the routes [at] 0, 1, ... (a few at most) extra edge spacings out whose middle segment is at least
     * the edge spacing from the middle segments of the [loops] it runs beside, so that loops of one node do not share
     * a line.
     */
    private fun clearOf(loops: List<List<GraphPoint>>, at: (Int) -> List<GraphPoint>): List<GraphPoint> {
        fun clashes(route: List<GraphPoint>) = loops.any { other -> tooClose(route[1], route[2], other[1], other[2], edgeSpacing) }
        var extra = 0
        var route = at(extra)
        while (clashes(route) && MAX_LOOP_BUMPS > extra) {
            extra++
            route = at(extra)
        }
        return route
    }

    /**
     * The [routes] that are loops of the owner [owner] on [side]: four points, one end on the side and the other there
     * too or on one of the owner's ports ([ownerPorts]).
     */
    private fun loopsOn(owner: LoopRect, side: BorderSide, ownerPorts: List<LoopRect>, routes: Collection<List<GraphPoint>>): List<List<GraphPoint>> {
        fun onSide(p: GraphPoint) = null != alongSide(p, owner, side)
        fun atOwner(p: GraphPoint) = onSide(p) || ownerPorts.any { it.containsClosed(p, LOOP_EPS) }
        return routes.filter { LOOP_POINTS == it.size && atOwner(it.first()) && atOwner(it.last()) && (onSide(it.first()) || onSide(it.last())) }
    }

    /**
     * The [k]th edge between a port ([port], on [side] of its owner [owner]) and the owner itself, drawn like a self
     * loop (part 1 H14): out of the port along the side's outward normal, along the side and back into the owner
     * through the same side, beside the port. The route runs from the port to the owner; it goes towards the middle of
     * the side, or the other way when there is no room for it there. It comes back clear of the [neighbours] (the
     * other ports on that side, by half the margin) and of the places along the side [taken] by other ends (by the
     * edge spacing), and runs out beyond the neighbours it passes.
     */
    fun portLoop(
        port: LoopRect,
        owner: LoopRect,
        side: BorderSide,
        k: Int,
        neighbours: List<LoopRect> = emptyList(),
        taken: List<Double> = emptyList(),
        /** How many edge spacings further out than the [k]th loop's depth it runs (to keep clear of other loops). */
        extra: Int = 0
    ): List<GraphPoint> {
        val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
        fun span(r: LoopRect) = if (horizontal) r.left..r.right else r.top..r.bottom
        val portSpan = span(port)
        val portMid = (portSpan.start + portSpan.endInclusive) / 2.0
        val beside = beside(portSpan, span(owner), k, neighbours.map { span(it) }, taken)
        // Out beyond the port, the owner's side (a port placed inside its owner is within the side) and the
        // neighbours that the loop passes.
        val passed = neighbours.filter { span(it).endInclusive > min(portMid, beside) && span(it).start < max(portMid, beside) }
        val far = outermost(passed + port + owner, side) + outward(side) * (2 * margin + (k + extra) * edgeSpacing)
        fun at(along: Double, across: Double) = if (horizontal) GraphPoint(along, across) else GraphPoint(across, along)
        return listOf(at(portMid, outer(port, side)), at(portMid, far), at(beside, far), at(beside, outer(owner, side)))
    }

    /** 1 when [side] faces towards growing coordinates (right, bottom), -1 otherwise. */
    private fun outward(side: BorderSide) = if (BorderSide.RIGHT == side || BorderSide.BOTTOM == side) 1.0 else -1.0

    /** The coordinate of [r]'s [side]. */
    private fun outer(r: LoopRect, side: BorderSide) = when (side) {
        BorderSide.LEFT -> r.left
        BorderSide.RIGHT -> r.right
        BorderSide.TOP -> r.top
        BorderSide.BOTTOM -> r.bottom
    }

    /** The [side] of [rects] that is furthest out in that side's direction. */
    private fun outermost(rects: List<LoopRect>, side: BorderSide): Double {
        val outers = rects.map { outer(it, side) }
        return if (0.0 < outward(side)) outers.max() else outers.min()
    }

    /** Where [p] is along [side] of [r], when it is on that side; null otherwise. */
    private fun alongSide(p: GraphPoint, r: LoopRect, side: BorderSide): Double? {
        val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
        val across = if (horizontal) p.y else p.x
        val along = if (horizontal) p.x else p.y
        val span = if (horizontal) r.left..r.right else r.top..r.bottom
        return along.takeIf { LOOP_EPS > abs(across - outer(r, side)) && along in span }
    }

    /**
     * Where along the owner's [sideRange] the [k]th loop of a port (along the side at [portSpan]) comes back: beside
     * the port towards the side's middle, or the other way when there is no room there, inside the side's ends, half
     * the margin clear of the port and its [neighbours] and the edge spacing clear of the [taken] places, nearer the
     * port when there is no room further out. Where the side
     * has no such place, in the middle of the nearest gap between the ports and the taken places. A side shorter than
     * the margin has only its middle.
     */
    private fun beside(
        portSpan: ClosedRange<Double>,
        sideRange: ClosedRange<Double>,
        k: Int,
        neighbours: List<ClosedRange<Double>>,
        taken: List<Double>
    ): Double {
        val portMid = (portSpan.start + portSpan.endInclusive) / 2.0
        val sideMid = (sideRange.start + sideRange.endInclusive) / 2.0
        val free = min(sideMid, sideRange.start + margin / 2.0)..max(sideMid, sideRange.endInclusive - margin / 2.0)
        val reach = (portSpan.endInclusive - portSpan.start) / 2.0 + margin + k * edgeSpacing
        val towardsMiddle = if (portMid <= sideMid) 1.0 else -1.0
        val takenRanges = taken.map { (it - edgeSpacing)..(it + edgeSpacing) }
        val blocked = (neighbours + portSpan).map { (it.start - margin / 2.0)..(it.endInclusive + margin / 2.0) } + takenRanges
        val wanted = portMid + towardsMiddle * reach
        val otherWay = portMid - towardsMiddle * reach
        // Where there is no room that far out: nearer the port, still clear, on the same side of it.
        return freeFrom(wanted, towardsMiddle, free, blocked)
            ?: freeFrom(otherWay, -towardsMiddle, free, blocked)
            ?: freeFrom(otherWay.coerceIn(free), towardsMiddle, free, blocked)?.takeIf { 0.0 > (it - portMid) * towardsMiddle }
            ?: freeFrom(wanted.coerceIn(free), -towardsMiddle, free, blocked)?.takeIf { 0.0 < (it - portMid) * towardsMiddle }
            ?: gapMiddles(free, neighbours + portSpan + takenRanges).minByOrNull { abs(it - wanted) }
            ?: (portMid - towardsMiddle * reach).coerceIn(free)
    }

    /** The middles of the gaps in [free] between the [blocked] ranges. */
    private fun gapMiddles(free: ClosedRange<Double>, blocked: List<ClosedRange<Double>>): List<Double> {
        val result = mutableListOf<Double>()
        var from = free.start
        blocked.sortedBy { it.start }.forEach { b ->
            if (from + LOOP_EPS < b.start && from < free.endInclusive) result.add((from + min(b.start, free.endInclusive)) / 2.0)
            from = max(from, b.endInclusive)
        }
        if (from + LOOP_EPS < free.endInclusive) result.add((from + free.endInclusive) / 2.0)
        return result
    }

    /** The first place from [start] on, going in direction [dir], that is in [free] and outside [blocked]; null if none. */
    private fun freeFrom(start: Double, dir: Double, free: ClosedRange<Double>, blocked: List<ClosedRange<Double>>): Double? {
        var p = start
        var hit = blocked.firstOrNull { p > it.start + LOOP_EPS && p < it.endInclusive - LOOP_EPS }
        while (p in free && null != hit) {
            p = if (0.0 < dir) hit.endInclusive else hit.start
            hit = blocked.firstOrNull { p > it.start + LOOP_EPS && p < it.endInclusive - LOOP_EPS }
        }
        return p.takeIf { it in free }
    }
}

/**
 * The nesting levels of [count] loops on one side of a node, each further out than the one before: the first level
 * (a few at most beyond the usual one) whose loop ([loopAt]) has its middle segment at least [spacing] from the
 * parallel [segments] of other routes, so that spreading does not push it onto a loop beside it. A loop goes beyond
 * its usual level only where the outermost loop, as far beyond its own, is not [blocked] (near another node or out of
 * a container), so the loops after it still fit; otherwise it keeps the level after the loop inside it.
 */
private fun clearLevels(
    count: Int,
    segments: List<Pair<GraphPoint, GraphPoint>>,
    spacing: Double,
    blocked: (Int) -> Boolean,
    loopAt: (Int) -> List<GraphPoint>
): List<Int> {
    fun clashes(route: List<GraphPoint>) = segments.any { (c, d) -> tooClose(route[1], route[2], c, d, spacing) }
    val levels = mutableListOf<Int>()
    repeat(count) { i ->
        val k = (levels.lastOrNull() ?: -1) + 1
        // A level beyond the usual one only where the outermost loop, pushed out as far, still fits.
        levels.add((k..k + MAX_LOOP_BUMPS).firstOrNull { j -> (i == j || !blocked(j + count - 1 - i)) && !clashes(loopAt(j)) } ?: k)
    }
    return levels
}

/** Whether the parallel segments [a]-[b] and [c]-[d] run side by side closer than [spacing]. */
private fun tooClose(a: GraphPoint, b: GraphPoint, c: GraphPoint, d: GraphPoint, spacing: Double): Boolean {
    val horizontal = LOOP_EPS > abs(a.y - b.y) && LOOP_EPS > abs(c.y - d.y)
    val vertical = LOOP_EPS > abs(a.x - b.x) && LOOP_EPS > abs(c.x - d.x)
    val across = if (horizontal) abs(a.y - c.y) else abs(a.x - c.x)
    val (lo1, hi1) = if (horizontal) min(a.x, b.x) to max(a.x, b.x) else min(a.y, b.y) to max(a.y, b.y)
    val (lo2, hi2) = if (horizontal) min(c.x, d.x) to max(c.x, d.x) else min(c.y, d.y) to max(c.y, d.y)
    return (horizontal || vertical) && LOOP_EPS < min(hi1, hi2) - max(lo1, lo2) && spacing - LOOP_EPS > across
}
