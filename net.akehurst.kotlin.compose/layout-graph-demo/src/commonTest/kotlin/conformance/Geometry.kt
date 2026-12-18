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

package net.akehurst.kotlin.compose.layout.graph.demo.conformance

import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.NodeOutline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Two numbers closer than this are equal (formal spec part 1, section 1). */
internal const val EPS = 1e-6

/** An axis-parallel rectangle, in dp. */
internal data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val centre: GraphPoint get() = GraphPoint((left + right) / 2.0, (top + bottom) / 2.0)

    /** The smallest box holding this one and [other]. */
    fun union(other: Box): Box = Box(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

    /** This box grown by [d] on every side. */
    fun grown(d: Double): Box = Box(left - d, top - d, right + d, bottom + d)

    /** Whether the interiors of this box and [other] meet. */
    fun interiorsMeet(other: Box): Boolean = EPS < min(right, other.right) - max(left, other.left) && EPS < min(bottom, other.bottom) - max(top, other.top)

    /** Whether [other] lies inside this box (borders may touch). */
    fun holds(other: Box): Boolean = left - EPS <= other.left && top - EPS <= other.top && other.right <= right + EPS && other.bottom <= bottom + EPS

    /** The distance between this box and [other]; 0 when they touch or overlap. */
    fun distanceTo(other: Box): Double {
        val dx = max(0.0, max(other.left - right, left - other.right))
        val dy = max(0.0, max(other.top - bottom, top - other.bottom))
        return hypot(dx, dy)
    }

    companion object {
        /** The box at [x], [y] of the given size. */
        fun of(x: Double, y: Double, width: Double, height: Double): Box = Box(x, y, x + width, y + height)

        /** The smallest box holding all [points]. */
        fun around(points: Collection<GraphPoint>): Box = Box(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }
}

/** A straight piece of a route. */
internal data class Segment(val a: GraphPoint, val b: GraphPoint) {
    val length: Double get() = hypot(b.x - a.x, b.y - a.y)
    val isHorizontal: Boolean get() = EPS > abs(a.y - b.y)
    val isVertical: Boolean get() = EPS > abs(a.x - b.x)
}

/** The segments of [route], in order. */
internal fun segmentsOf(route: List<GraphPoint>): List<Segment> = route.zipWithNext { a, b -> Segment(a, b) }

/** The length of [route]. */
internal fun lengthOf(route: List<GraphPoint>): Double = segmentsOf(route).sumOf { it.length }

private fun cross(o: GraphPoint, a: GraphPoint, b: GraphPoint): Double = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

/** -1, 0 or 1: on which side of the line through [o] and [a] the point [b] is; 0 when it is on the line. */
private fun side(o: GraphPoint, a: GraphPoint, b: GraphPoint): Int {
    val c = cross(o, a, b)
    // Scaled by the lengths, so the test is about the angle and not about how long the segments are.
    val scale = max(1.0, hypot(a.x - o.x, a.y - o.y) * hypot(b.x - o.x, b.y - o.y))
    return when {
        EPS * scale < c -> 1
        -EPS * scale > c -> -1
        else -> 0
    }
}

/**
 * Whether [s] and [t] cross properly: their interiors meet in exactly one point that is not an end of either,
 * and they are not collinear (formal spec part 3, A1).
 */
internal fun crossProperly(s: Segment, t: Segment): Boolean {
    val d1 = side(s.a, s.b, t.a)
    val d2 = side(s.a, s.b, t.b)
    val d3 = side(t.a, t.b, s.a)
    val d4 = side(t.a, t.b, s.b)
    return 0 != d1 && 0 != d2 && 0 != d3 && 0 != d4 && d1 != d2 && d3 != d4
}

/** The route without repeated points and without points in the middle of a straight run. */
internal fun withoutCollinearPoints(route: List<GraphPoint>): List<GraphPoint> {
    val distinct = mutableListOf<GraphPoint>()
    route.forEach { p ->
        val last = distinct.lastOrNull()
        if (null == last || EPS < abs(last.x - p.x) || EPS < abs(last.y - p.y)) distinct.add(p)
    }
    val result = mutableListOf<GraphPoint>()
    distinct.forEach { p ->
        while (2 <= result.size && 0 == side(result[result.size - 2], result[result.size - 1], p)) {
            result.removeAt(result.size - 1)
        }
        result.add(p)
    }
    return result
}

/** The distance between [s] and [box]; 0 when the segment touches or enters it. */
internal fun distance(s: Segment, box: Box): Double {
    if (meets(s, box)) return 0.0
    val corners = listOf(
        GraphPoint(box.left, box.top), GraphPoint(box.right, box.top),
        GraphPoint(box.right, box.bottom), GraphPoint(box.left, box.bottom)
    )
    val toCorners = corners.minOf { distance(it, s) }
    val toEnds = min(distance(s.a, box), distance(s.b, box))
    return min(toCorners, toEnds)
}

/** The distance between point [p] and [box]. */
internal fun distance(p: GraphPoint, box: Box): Double {
    val dx = max(0.0, max(box.left - p.x, p.x - box.right))
    val dy = max(0.0, max(box.top - p.y, p.y - box.bottom))
    return hypot(dx, dy)
}

/** The distance between point [p] and segment [s]. */
internal fun distance(p: GraphPoint, s: Segment): Double {
    val dx = s.b.x - s.a.x
    val dy = s.b.y - s.a.y
    val lengthSquared = dx * dx + dy * dy
    if (EPS * EPS > lengthSquared) return hypot(p.x - s.a.x, p.y - s.a.y)
    val t = (((p.x - s.a.x) * dx + (p.y - s.a.y) * dy) / lengthSquared).coerceIn(0.0, 1.0)
    return hypot(p.x - (s.a.x + t * dx), p.y - (s.a.y + t * dy))
}

/** Whether [s] touches or enters the closed [box] (Liang-Barsky clipping). */
internal fun meets(s: Segment, box: Box): Boolean = null != clippedRange(s, box.left, box.top, box.right, box.bottom)

/** Whether [s] meets the interior of [box]: it passes through the box, not only along or onto its border. */
internal fun meetsInterior(s: Segment, box: Box): Boolean = null != clippedRange(s, box.left + EPS, box.top + EPS, box.right - EPS, box.bottom - EPS)

/**
 * The part of [s] inside the closed box ([left], [top], [right], [bottom]), as the range of its parameter from 0 at
 * its start to 1 at its end (Liang-Barsky clipping); null when it misses the box or the box is empty.
 */
internal fun clippedRange(s: Segment, left: Double, top: Double, right: Double, bottom: Double): Pair<Double, Double>? {
    val dx = s.b.x - s.a.x
    val dy = s.b.y - s.a.y
    val checks = listOf(-dx to s.a.x - left, dx to right - s.a.x, -dy to s.a.y - top, dy to bottom - s.a.y)
    var t0 = 0.0
    var t1 = 1.0
    var missed = left > right || top > bottom
    for ((p, q) in checks) {
        when {
            missed -> break
            0.0 == p -> missed = 0.0 > q
            0.0 > p -> t0 = max(t0, q / p)
            else -> t1 = min(t1, q / p)
        }
        missed = missed || t0 > t1
    }
    return if (missed) null else t0 to t1
}

/** How far [s] and [t], both horizontal or both vertical, overlap along their line; 0 or less when they do not. */
internal fun overlapAlong(s: Segment, t: Segment): Double = if (s.isHorizontal) {
    min(max(s.a.x, s.b.x), max(t.a.x, t.b.x)) - max(min(s.a.x, s.b.x), min(t.a.x, t.b.x))
} else {
    min(max(s.a.y, s.b.y), max(t.a.y, t.b.y)) - max(min(s.a.y, s.b.y), min(t.a.y, t.b.y))
}

/** The distance across their line between [s] and [t], both horizontal or both vertical. */
internal fun distanceAcross(s: Segment, t: Segment): Double = if (s.isHorizontal) abs(s.a.y - t.a.y) else abs(s.a.x - t.a.x)

/** How many points sample an ellipse when measuring the distance to it. */
private const val ELLIPSE_SAMPLES = 720
private const val ELLIPSE_REFINEMENTS = 60

/** The distance from [p] to the outline curve of a node with outline [outline] filling [box]. */
internal fun distanceToOutline(outline: NodeOutline, box: Box, p: GraphPoint): Double = when (outline) {
    NodeOutline.Rectangle -> distanceToBorder(box, p)
    is NodeOutline.RoundedRectangle -> {
        val r = min(outline.cornerRadius, min(box.width, box.height) / 2.0)
        // Signed distance of a rounded box, made absolute: 0 on the border.
        val qx = abs(p.x - box.centre.x) - (box.width / 2.0 - r)
        val qy = abs(p.y - box.centre.y) - (box.height / 2.0 - r)
        abs(hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r)
    }
    NodeOutline.Ellipse -> distanceToEllipse(box, p)
    is NodeOutline.Polygon -> {
        val corners = outline.points.map { GraphPoint(box.left + it.x * box.width, box.top + it.y * box.height) }
        (corners + corners.first()).zipWithNext { a, b -> distance(p, Segment(a, b)) }.min()
    }
}

/**
 * The distance from [p] to the ellipse in [box]: the nearest of [ELLIPSE_SAMPLES] points by angle, then refined by a
 * ternary search within one sample step either side, so it is exact to well below 0.001 dp on large ellipses too.
 */
private fun distanceToEllipse(box: Box, p: GraphPoint): Double {
    fun at(t: Double) = hypot(box.centre.x + box.width / 2.0 * cos(t) - p.x, box.centre.y + box.height / 2.0 * sin(t) - p.y)
    val step = 2.0 * PI / ELLIPSE_SAMPLES
    val nearest = (0 until ELLIPSE_SAMPLES).minBy { at(it * step) } * step
    var lo = nearest - step
    var hi = nearest + step
    repeat(ELLIPSE_REFINEMENTS) {
        val m1 = lo + (hi - lo) / 3.0
        val m2 = hi - (hi - lo) / 3.0
        if (at(m1) < at(m2)) hi = m2 else lo = m1
    }
    return min(at(nearest), at((lo + hi) / 2.0))
}

/** Whether [p] is strictly inside [outline] drawn in [box]. */
internal fun insideOutline(outline: NodeOutline, box: Box, p: GraphPoint): Boolean = when (outline) {
    NodeOutline.Rectangle -> box.left < p.x && p.x < box.right && box.top < p.y && p.y < box.bottom
    is NodeOutline.RoundedRectangle -> {
        val r = min(outline.cornerRadius, min(box.width, box.height) / 2.0)
        val qx = abs(p.x - box.centre.x) - (box.width / 2.0 - r)
        val qy = abs(p.y - box.centre.y) - (box.height / 2.0 - r)
        0.0 > hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r
    }
    NodeOutline.Ellipse -> {
        val u = (p.x - box.centre.x) / (box.width / 2.0)
        val v = (p.y - box.centre.y) / (box.height / 2.0)
        1.0 > u * u + v * v
    }
    is NodeOutline.Polygon -> {
        val corners = outline.points.map { GraphPoint(box.left + it.x * box.width, box.top + it.y * box.height) }
        // Ray casting to the right; a point on an edge counts as outside, as distanceToOutline is 0 there.
        (corners + corners.first()).zipWithNext().count { (a, b) ->
            (a.y > p.y) != (b.y > p.y) && p.x < a.x + (p.y - a.y) * (b.x - a.x) / (b.y - a.y)
        }.let { 1 == it % 2 }
    }
}

/** The distance from [p] to the border of [box], inside or outside it. */
internal fun distanceToBorder(box: Box, p: GraphPoint): Double {
    val outside = distance(p, box)
    return if (0.0 < outside) outside else minOf(p.x - box.left, box.right - p.x, p.y - box.top, box.bottom - p.y)
}

/** The point at arc length [along] (a fraction of the whole length) of [route]. */
internal fun pointAlong(route: List<GraphPoint>, along: Double): GraphPoint {
    var remaining = along * lengthOf(route)
    segmentsOf(route).forEach { s ->
        if (remaining <= s.length) {
            val t = if (0.0 == s.length) 0.0 else remaining / s.length
            return GraphPoint(s.a.x + t * (s.b.x - s.a.x), s.a.y + t * (s.b.y - s.a.y))
        }
        remaining -= s.length
    }
    return route.last()
}
