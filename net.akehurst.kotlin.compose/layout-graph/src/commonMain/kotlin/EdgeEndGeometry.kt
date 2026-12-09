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

/**
 * Moves each slot (in order along the side) onto the centre line of its other end ([others]), so the edge needs no
 * jog, when that line is within [reach] of the slot, keeps the slots in order, stays at least [minGap] from the
 * neighbouring slots and the [fixed] positions, and stays at least [minGap] inside the side.
 */
internal fun snapToOtherEnds(
    slots: List<Double>,
    others: List<Double>,
    fixed: List<Double>,
    reach: Double,
    minGap: Double,
    sideStart: Double,
    sideEnd: Double
): List<Double> {
    val result = slots.toMutableList()
    result.indices.forEach { i ->
        val wanted = others[i]
        // The side's ends count as neighbours too, so a snapped end keeps clear of the node's corners.
        val before = result.getOrNull(i - 1) ?: sideStart
        val after = result.getOrNull(i + 1) ?: sideEnd
        val clear = fixed.none { abs(it - wanted) < minGap } && wanted - before >= minGap && after - wanted >= minGap
        if (reach >= abs(wanted - result[i]) && clear) result[i] = wanted
    }
    return result
}

/**
 * Points that take an edge from [anchor] out of its side of [n] (a stub [gap] out), round the end of that side
 * nearer to [faces], and past the far side of [n] when the line from there to [faces] would still cross [n].
 * For an anchor whose other end [faces] is not in front of its side.
 */
internal fun aroundNode(n: CompoundNodeLayout, anchor: EdgeEndAnchor, faces: GraphPoint, gap: Double): List<GraphPoint> {
    // Work as if the anchor were on the top side: u along the side, v down into the node.
    val toFrame: (GraphPoint) -> GraphPoint = when (anchor.side) {
        BorderSide.TOP -> { p -> p }
        BorderSide.BOTTOM -> { p -> GraphPoint(p.x, -p.y) }
        BorderSide.LEFT -> { p -> GraphPoint(p.y, p.x) }
        BorderSide.RIGHT -> { p -> GraphPoint(p.y, -p.x) }
    }
    val fromFrame: (GraphPoint) -> GraphPoint = when (anchor.side) {
        BorderSide.TOP -> { p -> p }
        BorderSide.BOTTOM -> { p -> GraphPoint(p.x, -p.y) }
        BorderSide.LEFT -> { p -> GraphPoint(p.y, p.x) }
        BorderSide.RIGHT -> { p -> GraphPoint(-p.y, p.x) }
    }
    val c1 = toFrame(GraphPoint(n.globalX, n.globalY))
    val c2 = toFrame(GraphPoint(n.globalX + n.width, n.globalY + n.height))
    val left = minOf(c1.x, c2.x)
    val right = maxOf(c1.x, c2.x)
    val top = minOf(c1.y, c2.y)
    val bottom = maxOf(c1.y, c2.y)
    val a = toFrame(anchor.point)
    val f = toFrame(faces)
    val stub = GraphPoint(a.x, top - gap)
    val aroundX = if (f.x < (left + right) / 2.0) left - gap else right + gap
    val corner = GraphPoint(aroundX, top - gap)
    val pastFar = GraphPoint(aroundX, bottom + gap)
    val crosses = segmentCrossesRect(corner, f, left, top, right, bottom)
    return (if (crosses) listOf(stub, corner, pastFar) else listOf(stub, corner)).map(fromFrame)
}

/** Whether the segment from [p] to [q] passes through the inside of the rectangle (touching its border does not count). */
internal fun segmentCrossesRect(p: GraphPoint, q: GraphPoint, left: Double, top: Double, right: Double, bottom: Double): Boolean {
    val eps = 1e-6
    var t0 = 0.0
    var t1 = 1.0
    val dx = q.x - p.x
    val dy = q.y - p.y
    // Liang-Barsky clipping against the rectangle shrunk by eps.
    val checks = listOf(-dx to p.x - (left + eps), dx to (right - eps) - p.x, -dy to p.y - (top + eps), dy to (bottom - eps) - p.y)
    var inside = true
    checks.forEach { (pk, qk) ->
        if (abs(pk) < eps) {
            if (0.0 > qk) inside = false
        } else {
            val r = qk / pk
            if (0.0 > pk) t0 = maxOf(t0, r) else t1 = minOf(t1, r)
        }
    }
    return inside && t0 < t1
}
