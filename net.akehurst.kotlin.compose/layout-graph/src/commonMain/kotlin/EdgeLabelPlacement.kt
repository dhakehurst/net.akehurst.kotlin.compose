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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** How a label sits on its edge. */
enum class EdgeLabelPlacement {
    /** Centred on the line, sliding along it to avoid other labels and nodes. */
    ON_LINE,

    /**
     * Beside the line, clear of it and of the end symbol, as UML draws role names and multiplicities: a START or END
     * label next to its end, a MIDDLE label next to the middle. It goes above a horizontal line or right of a vertical
     * one, or on the other side, or further along, wherever it crosses no edge, node or other label.
     */
    BESIDE_LINE
}

/** Steps tried along the route for a label beside its line, beyond the nearest place. */
private const val BESIDE_ALONG_STEPS = 40

/** Steps tried further out from the line for a label beside it, beyond just clear of it. */
private const val BESIDE_OUT_STEPS = 8

/**
 * Centres for a label beside its route, best first. A START or END label starts [gap] along the route from its end
 * and hangs along the route away from the end; a MIDDLE label is centred on the middle. Places nearer that start come
 * first, counting a step of [step] along the route and a step further out from the line alike; at each place the
 * preferred side first (above a horizontal line, right of a vertical one), then the other. The label keeps at least
 * [EdgeLabelToPlace.clearance] from the line.
 */
internal fun besideCandidates(l: EdgeLabelToPlace, step: Float, gap: Float): Sequence<Offset> = sequence {
    val route = if (EdgeContentPosition.END == l.position) l.route.asReversed() else l.route
    val length = routeLength(route)
    val safeStep = step.coerceAtLeast(1f).toDouble()
    val middle = EdgeContentPosition.MIDDLE == l.position
    fun alongs(k: Int): List<Double> = when {
        middle && 0 == k -> listOf(length / 2.0)
        middle -> listOf(length / 2.0 + k * safeStep, length / 2.0 - k * safeStep)
        else -> listOf(gap + k * safeStep)
    }
    for (total in 0..(BESIDE_ALONG_STEPS + BESIDE_OUT_STEPS)) {
        for (out in 0..min(total, BESIDE_OUT_STEPS)) {
            val k = total - out
            if (BESIDE_ALONG_STEPS < k) continue
            alongs(k).filter { it in 0.0..length }.forEach { d -> yieldAll(besideAt(l, route, d, out * safeStep.toFloat(), middle)) }
        }
    }
}

/** The two places beside [route] at [d] along it, [extra] further out than [EdgeLabelToPlace.clearance], preferred side first. */
private fun besideAt(l: EdgeLabelToPlace, route: List<GraphPoint>, d: Double, extra: Float, middle: Boolean): List<Offset> {
    val (p, angle) = pointAlongRoute(route, d)
    val tx = cos(angle)
    val ty = sin(angle)
    // From an end the label hangs along the route away from the end; in the middle it is centred.
    val alongShift = if (middle) 0f else abs(tx) * l.width / 2f + abs(ty) * l.height / 2f
    val normal = Offset(-ty, tx)
    val preferredFirst = if (abs(tx) >= abs(ty)) 0f > normal.y else 0f < normal.x
    val sides = if (preferredFirst) listOf(normal, -normal) else listOf(-normal, normal)
    return sides.map { n ->
        val out = l.clearance + extra + abs(n.x) * l.width / 2f + abs(n.y) * l.height / 2f
        Offset(p.x.toFloat() + tx * alongShift + n.x * out, p.y.toFloat() + ty * alongShift + n.y * out)
    }
}

/** Whether the segment [a]-[b] runs through the inside of [r] (more than half a pixel in). */
internal fun segmentCrossesBox(a: Offset, b: Offset, r: Rect): Boolean {
    val left = r.left + 0.5f
    val top = r.top + 0.5f
    val right = r.right - 0.5f
    val bottom = r.bottom - 0.5f
    val dx = b.x - a.x
    val dy = b.y - a.y
    // Liang-Barsky clipping: the part of the segment, from t0 to t1, between each pair of sides.
    var t0 = 0f
    var t1 = 1f
    var inside = left < right && top < bottom
    if (0f == dx) {
        inside = inside && a.x in left..right
    } else {
        val ta = (left - a.x) / dx
        val tb = (right - a.x) / dx
        t0 = maxOf(t0, minOf(ta, tb))
        t1 = minOf(t1, maxOf(ta, tb))
    }
    if (0f == dy) {
        inside = inside && a.y in top..bottom
    } else {
        val ta = (top - a.y) / dy
        val tb = (bottom - a.y) / dy
        t0 = maxOf(t0, minOf(ta, tb))
        t1 = minOf(t1, maxOf(ta, tb))
    }
    return inside && t0 < t1
}

/**
 * The [segments] that a label beside [l]'s route can reach: those near the route's bounding box, by the label's size,
 * its clearance and how far out it may go ([step] at a time).
 */
internal fun segmentsNear(l: EdgeLabelToPlace, segments: List<Pair<Offset, Offset>>, step: Float): List<Pair<Offset, Offset>> {
    if (l.route.isEmpty()) return emptyList()
    val reach = l.width + l.height + l.clearance + (BESIDE_OUT_STEPS + 1) * step
    val left = l.route.minOf { it.x }.toFloat() - reach
    val right = l.route.maxOf { it.x }.toFloat() + reach
    val top = l.route.minOf { it.y }.toFloat() - reach
    val bottom = l.route.maxOf { it.y }.toFloat() + reach
    return segments.filter { (a, b) ->
        minOf(a.x, b.x) <= right && maxOf(a.x, b.x) >= left && minOf(a.y, b.y) <= bottom && maxOf(a.y, b.y) >= top
    }
}
