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

private const val EPS = 1e-6

/** The segments of [route]. */
internal fun segmentsOf(route: List<GraphPoint>): List<Pair<GraphPoint, GraphPoint>> = route.zipWithNext()

/** Whether [a] and [b] are both horizontal or both vertical, on lines at most [distance] apart, and overlap along them. */
internal fun runAlongside(a: Pair<GraphPoint, GraphPoint>, b: Pair<GraphPoint, GraphPoint>, distance: Double): Boolean {
    val aH = EPS > abs(a.first.y - a.second.y)
    val bH = EPS > abs(b.first.y - b.second.y)
    val aV = EPS > abs(a.first.x - a.second.x)
    val bV = EPS > abs(b.first.x - b.second.x)
    return when {
        aH && bH && !aV && !bV -> abs(a.first.y - b.first.y) <= distance + EPS &&
            EPS < min(max(a.first.x, a.second.x), max(b.first.x, b.second.x)) - max(min(a.first.x, a.second.x), min(b.first.x, b.second.x))
        aV && bV && !aH && !bH -> abs(a.first.x - b.first.x) <= distance + EPS &&
            EPS < min(max(a.first.y, a.second.y), max(b.first.y, b.second.y)) - max(min(a.first.y, a.second.y), min(b.first.y, b.second.y))
        else -> false
    }
}

/** Whether routes [a] and [b] share (part of) a segment. */
internal fun shareSegment(a: List<GraphPoint>, b: List<GraphPoint>): Boolean = segmentsOf(a).any { s -> segmentsOf(b).any { t -> runAlongside(s, t, 0.0) } }

/** Whether a segment of [route] runs through the inside of [n] (more than half a dp in). */
internal fun crossesNode(route: List<GraphPoint>, n: CompoundNodeLayout): Boolean {
    val left = n.globalX + 0.5
    val top = n.globalY + 0.5
    val right = n.globalX + n.width - 0.5
    val bottom = n.globalY + n.height - 0.5
    return segmentsOf(route).any { (a, b) ->
        if (EPS > abs(a.y - b.y)) {
            a.y > top && a.y < bottom && EPS < min(right, max(a.x, b.x)) - max(left, min(a.x, b.x))
        } else {
            a.x > left && a.x < right && EPS < min(bottom, max(a.y, b.y)) - max(top, min(a.y, b.y))
        }
    }
}

/** Whether [p] is on the border of [n]'s bounding box. */
internal fun onBorderOf(n: CompoundNodeLayout, p: GraphPoint): Boolean {
    val inX = p.x > n.globalX - EPS && p.x < n.globalX + n.width + EPS
    val inY = p.y > n.globalY - EPS && p.y < n.globalY + n.height + EPS
    val onX = EPS > abs(p.x - n.globalX) || EPS > abs(p.x - (n.globalX + n.width))
    val onY = EPS > abs(p.y - n.globalY) || EPS > abs(p.y - (n.globalY + n.height))
    return inX && inY && (onX || onY)
}
