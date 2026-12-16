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

/** Largest part of half a side that the ends of a self loop may span. */
private const val LOOP_MAX_SPAN = 0.8

/**
 * Places self loops (edges whose source and target are the same node): each is a small rectangular loop out of one
 * side of its node and back into it. The side is one that has room for the loops (no other node within them), then
 * one that the fewest other routes pass through, then the one with the fewest other edge ends; on ties right, left,
 * bottom, top. Several loops on one node nest, each [edgeSpacing]
 * further out and wider than the one inside it.
 */
internal class SelfLoopPlacer(private val margin: Double, private val edgeSpacing: Double) {

    /**
     * Routes for [loops], given the [routes] of the [others] edges (their ends, and [fixedEnds], count against a side). [rectById]
     * holds every node; [related] says whether a node is the loop's node, contains it or is inside it, and so is no
     * obstacle to its loops; [holders] gives the boxes of the containers a node is inside, which its loops stay in.
     */
    fun place(
        loops: List<RouterEdge>,
        others: List<RouterEdge>,
        routes: Map<String, List<GraphPoint>>,
        rectById: Map<String, LoopRect>,
        related: (loopNodeId: String, otherNodeId: String) -> Boolean,
        /** Other lines' ends at node sides (for example buses'), by node id and side, one entry per end. */
        fixedEnds: List<Pair<String, BorderSide>> = emptyList(),
        holders: (loopNodeId: String) -> List<LoopRect> = { emptyList() }
    ): Map<String, List<GraphPoint>> {
        if (loops.isEmpty()) return emptyMap()
        val endsByNodeSide = mutableMapOf<Pair<String, BorderSide>, Int>()
        fun count(key: Pair<String, BorderSide>) {
            endsByNodeSide[key] = (endsByNodeSide[key] ?: 0) + 1
        }
        fixedEnds.forEach(::count)
        others.forEach { e ->
            val r = routes[e.id]?.takeIf { 2 <= it.size } ?: return@forEach
            rectById[e.sourceId]?.let { sideLeft(it, r.first(), r[1]) }?.let { count(e.sourceId to it) }
            rectById[e.targetId]?.let { sideLeft(it, r.last(), r[r.size - 2]) }?.let { count(e.targetId to it) }
        }
        val passing = others.mapNotNull { e -> routes[e.id]?.takeIf { 2 <= it.size }?.let { e to it.zipWithNext() } }
        val result = mutableMapOf<String, List<GraphPoint>>()
        val loopsByNode = loops.filter { it.sourceId == it.targetId }.groupBy { it.sourceId }
        loopsByNode.keys.sorted().forEach { nodeId ->
            val onNode = loopsByNode.getValue(nodeId)
            val r = rectById[nodeId] ?: return@forEach
            val sorted = onNode.sortedBy { it.id }
            val obstacles = rectById.entries.filter { (id, _) -> !related(nodeId, id) }.map { it.value }
            val containers = holders(nodeId)
            val side = LOOP_SIDES.sortedWith(
                compareBy(
                    { side -> hardProblems(r, side, sorted.size, obstacles, containers) },
                    { side -> routesThrough(loopArea(r, side, sorted.size), nodeId, passing) },
                    { side -> endsByNodeSide[nodeId to side] ?: 0 }
                )
            ).first()
            sorted.forEachIndexed { k, e -> result[e.id] = loop(r, side, k) }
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
     * The [k]th edge between a port ([port], on [side] of its owner [owner]) and the owner itself, drawn like a self
     * loop (part 1 H14): out of the port along the side's outward normal, along the side and back into the owner
     * through the same side, beside the port. The route runs from the port to the owner; it goes towards the middle of
     * the side, or the other way when there is no room for it there.
     */
    fun portLoop(port: LoopRect, owner: LoopRect, side: BorderSide, k: Int): List<GraphPoint> {
        val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
        val portMid = if (horizontal) port.cx else port.cy
        val beside = if (horizontal) {
            beside(port.cx, (port.right - port.left) / 2.0, owner.left, owner.right, k)
        } else {
            beside(port.cy, (port.bottom - port.top) / 2.0, owner.top, owner.bottom, k)
        }
        // Across the side: from the port's outer edge, out, and back to the owner's side.
        val (portOuter, ownerSide, out) = when (side) {
            BorderSide.LEFT -> Triple(port.left, owner.left, -1.0)
            BorderSide.RIGHT -> Triple(port.right, owner.right, 1.0)
            BorderSide.TOP -> Triple(port.top, owner.top, -1.0)
            BorderSide.BOTTOM -> Triple(port.bottom, owner.bottom, 1.0)
        }
        // Out beyond the port and the owner's side both (a port placed inside its owner is within the side).
        val outermost = if (0.0 < out) max(portOuter, ownerSide) else min(portOuter, ownerSide)
        val far = outermost + out * (2 * margin + k * edgeSpacing)
        fun at(along: Double, across: Double) = if (horizontal) GraphPoint(along, across) else GraphPoint(across, along)
        return listOf(at(portMid, portOuter), at(portMid, far), at(beside, far), at(beside, ownerSide))
    }

    /**
     * Where along the owner's side (from [sideLo] to [sideHi]) the [k]th loop of a port (middle [portMid], half length
     * [halfPort]) comes back: beside the port towards the side's middle, or the other way when there is no room there,
     * and inside the side's ends. A side shorter than the margin has only its middle.
     */
    private fun beside(portMid: Double, halfPort: Double, sideLo: Double, sideHi: Double, k: Int): Double {
        val sideMid = (sideLo + sideHi) / 2.0
        val lo = min(sideMid, sideLo + margin / 2.0)
        val hi = max(sideMid, sideHi - margin / 2.0)
        val reach = halfPort + margin + k * edgeSpacing
        val towardsMiddle = if (portMid <= sideMid) 1.0 else -1.0
        val wanted = portMid + towardsMiddle * reach
        return if (wanted in lo..hi) wanted else (portMid - towardsMiddle * reach).coerceIn(lo, hi)
    }
}
