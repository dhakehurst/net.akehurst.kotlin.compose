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
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.atan2

/**
 * The path of a route through [points] (canvas coordinates), with [hops] drawn in [style]; [hopSize] is the half
 * width and the height of a hop. Hops bulge upwards (to the left on a vertical segment).
 */
internal fun lineWithHops(points: List<Offset>, hops: List<LineHop>, style: LineCrossingStyle, hopSize: Float): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    val hopsBySegment = if (LineCrossingStyle.NONE == style) emptyMap() else hops.groupBy { it.segmentIndex }
    for (k in 0 until points.lastIndex) {
        hopsBySegment[k]?.let { segmentHops -> hopsOnSegment(points[k], points[k + 1], segmentHops, style, hopSize) }
        lineTo(points[k + 1].x, points[k + 1].y)
    }
}

/** The hops on the segment from [a] to [b], each from the line to its start, over the crossing, to its end. */
private fun Path.hopsOnSegment(a: Offset, b: Offset, hops: List<LineHop>, style: LineCrossingStyle, hopSize: Float) {
    val length = (b - a).getDistance()
    if (0f >= length) return
    val u = (b - a) / length
    // The normal on the upper side; for a vertical segment, the left side.
    val n = Offset(u.y, -u.x).let { if (0f < it.y || (0f == it.y && 0f < it.x)) -it else it }
    hops.sortedBy { it.start }.forEach { hop ->
        val start = a + u * hop.start.toFloat()
        val end = a + u * hop.end.toFloat()
        lineTo(start.x, start.y)
        if (LineCrossingStyle.ARC == style) {
            arcHop(start, end, u, n, hopSize)
        } else {
            val up = start + u * hopSize + n * hopSize
            val down = end - u * hopSize + n * hopSize
            lineTo(up.x, up.y)
            lineTo(down.x, down.y)
            lineTo(end.x, end.y)
        }
    }
}

/** A semicircle from [start] to [end] over the line, or, when they are further apart, a flat-topped arc. */
private fun Path.arcHop(start: Offset, end: Offset, u: Offset, n: Offset, r: Float) {
    // Turning from -u to n, as Compose measures angles (clockwise on screen): +90 or -90 degrees.
    val quarter = normalisedDegrees(degrees(n) - degrees(-u))
    val first = start + u * r
    val last = end - u * r
    arcTo(Rect(first, r), degrees(-u), quarter, false)
    if (ARC_JOIN_EPS < (last - first).getDistance()) {
        val top = last + n * r
        lineTo(top.x, top.y)
    }
    arcTo(Rect(last, r), degrees(n), quarter, false)
}

private const val ARC_JOIN_EPS = 0.01f

private fun degrees(v: Offset): Float = (atan2(v.y.toDouble(), v.x.toDouble()) * HALF_TURN_DEGREES / PI).toFloat()

private fun normalisedDegrees(d: Float): Float {
    var r = d % FULL_TURN_DEGREES
    if (HALF_TURN_DEGREES < r) r -= FULL_TURN_DEGREES
    if (-HALF_TURN_DEGREES >= r) r += FULL_TURN_DEGREES
    return r
}
