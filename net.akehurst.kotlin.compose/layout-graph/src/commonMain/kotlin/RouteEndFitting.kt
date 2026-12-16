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

/** Within this distance two coordinates are the same. */
private const val FIT_EPS = 1e-6

/** Halvings when an end segment that misses a curved outline slides towards the node's centre. */
private const val SLIDE_STEPS = 40

/** How far (dp) past the point where it first touches the outline a sliding end segment goes. */
private const val SLIDE_INSET = 1.0

/**
 * Moves the ends of orthogonal routes onto the outlines of their nodes and ports (spec part 2, S8), for the nodes
 * and ports in [outlineById] (those whose outline is not a rectangle).
 */
internal class RouteEndFitter(private val nodeLayouts: Map<String, CompoundNodeLayout>, private val outlineById: Map<String, NodeOutline>) {

    private fun same(a: GraphPoint, b: GraphPoint) = FIT_EPS >= abs(a.x - b.x) && FIT_EPS >= abs(a.y - b.y)

    /**
     * Where the line from [next] through [end] meets the outline of [nodeId], or null when it misses it, or when
     * [next] is itself on the outline (a very short end segment).
     */
    private fun hitOf(end: GraphPoint, next: GraphPoint, nodeId: String): GraphPoint? {
        val outline = outlineById[nodeId]
        val n = nodeLayouts[nodeId]
        val hit = if (null == outline || null == n) null else outline.firstHit(OutlineBox(n.globalX, n.globalY, n.width, n.height), next, end)
        return hit?.takeIf { !same(it, next) }
    }

    /** The route with both its ends on the outlines of [sourceId] and [targetId]. */
    fun fitted(route: List<GraphPoint>, sourceId: String, targetId: String): List<GraphPoint> {
        val result = route.toMutableList()
        fitLast(result, targetId)
        result.reverse()
        fitLast(result, sourceId)
        result.reverse()
        return result
    }

    /**
     * Fits the last point of [points] to the outline of [nodeId], along the end segment (a route can repeat its end
     * point, so the segment runs to the nearest other point). When the end segment misses the outline (the router
     * spread the end towards a corner of the box), it slides along the side towards the centre, as far as needed
     * to meet the outline, if the segment before it runs along that side.
     */
    private fun fitLast(points: MutableList<GraphPoint>, nodeId: String) {
        val end = points.last()
        val j = points.indexOfLast { !same(it, end) }
        if (0 > j) return
        val hit = hitOf(end, points[j], nodeId)
        if (null != hit) {
            points[points.lastIndex] = hit
        } else if (canSlide(points, j)) {
            slide(points, j, nodeId)
        }
    }

    /** Whether the end segment, from point [j] to the end, is straight and the segment before it is at right angles. */
    private fun canSlide(points: List<GraphPoint>, j: Int): Boolean {
        val end = points.last()
        val next = points[j]
        val vertical = FIT_EPS > abs(next.x - end.x)
        val horizontal = FIT_EPS > abs(next.y - end.y)
        val before = points.subList(0, j).lastOrNull { !same(it, next) }
        return null != before && vertical != horizontal &&
            ((vertical && FIT_EPS > abs(before.y - next.y)) || (horizontal && FIT_EPS > abs(before.x - next.x)))
    }

    private fun slide(points: MutableList<GraphPoint>, j: Int, nodeId: String) {
        val n = nodeLayouts[nodeId] ?: return
        val end = points.last()
        val next = points[j]
        val vertical = FIT_EPS > abs(next.x - end.x)
        // The lateral position of the end segment: x for a vertical one, y for a horizontal one.
        val from = if (vertical) end.x else end.y
        val centre = if (vertical) n.globalX + n.width / 2.0 else n.globalY + n.height / 2.0
        fun moved(p: GraphPoint, lateral: Double) = if (vertical) GraphPoint(lateral, p.y) else GraphPoint(p.x, lateral)
        fun lateralAt(fraction: Double) = from + (centre - from) * fraction
        var lo = 0.0
        var hi = 1.0
        repeat(SLIDE_STEPS) {
            val mid = (lo + hi) / 2.0
            if (null == hitOf(moved(end, lateralAt(mid)), moved(next, lateralAt(mid)), nodeId)) lo = mid else hi = mid
        }
        // A little further in than where it first touches, so the segment meets the outline rather than grazing it.
        val touching = lateralAt(hi)
        val lateral = touching + (centre - touching).coerceIn(-SLIDE_INSET, SLIDE_INSET)
        val slid = hitOf(moved(end, lateral), moved(next, lateral), nodeId) ?: return
        for (i in j until points.lastIndex) points[i] = moved(points[i], lateral)
        points[points.lastIndex] = slid
    }
}
