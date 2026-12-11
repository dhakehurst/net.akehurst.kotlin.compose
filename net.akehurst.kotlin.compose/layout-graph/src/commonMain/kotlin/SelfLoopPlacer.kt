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

import kotlin.math.max
import kotlin.math.min

private typealias LoopRect = OrthogonalEdgeRouter.Rect

/** Sides tried for self loops, in order of preference when they are equally free. */
private val LOOP_SIDES = listOf(BorderSide.RIGHT, BorderSide.LEFT, BorderSide.BOTTOM, BorderSide.TOP)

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
     * obstacle to its loops.
     */
    fun place(
        loops: List<RouterEdge>,
        others: List<RouterEdge>,
        routes: Map<String, List<GraphPoint>>,
        rectById: Map<String, LoopRect>,
        related: (loopNodeId: String, otherNodeId: String) -> Boolean,
        /** Other lines' ends at node sides (for example buses'), by node id and side, one entry per end. */
        fixedEnds: List<Pair<String, BorderSide>> = emptyList()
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
            val side = LOOP_SIDES.sortedWith(
                compareBy(
                    { side -> obstacles.any { o -> overlaps(loopArea(r, side, sorted.size), o) } },
                    { side -> routesThrough(loopArea(r, side, sorted.size), nodeId, passing) },
                    { side -> endsByNodeSide[nodeId to side] ?: 0 }
                )
            ).first()
            sorted.forEachIndexed { k, e -> result[e.id] = loop(r, side, k) }
        }
        return result
    }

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
