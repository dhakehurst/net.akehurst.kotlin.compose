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

import net.akehurst.kotlin.compose.layout.graph.OrthogonalEdgeRouter.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Geometry shared by the GRID edge routers ([GridEdgeRouter]). Directions are numbered 0 right (+x), 1 down (+y),
// 2 left (-x), 3 up (-y); opposite ones are 2 apart.

internal const val GRID_EPS = 1e-6
internal const val GRID_DIRECTIONS = 4
internal val GRID_DX = intArrayOf(1, 0, -1, 0)
internal val GRID_DY = intArrayOf(0, 1, 0, -1)

/** The border two touching cells share: vertical (x = [line]) or horizontal (y = [line]), from [from] to [to] along it. */
internal class GridShared(val vertical: Boolean, val line: Double, val from: Double, val to: Double) {
    /** A point [across] the border and [along] it. */
    fun at(across: Double, along: Double) = if (vertical) GraphPoint(across, along) else GraphPoint(along, across)
    fun acrossOf(p: GraphPoint) = if (vertical) p.x else p.y
    fun alongOf(p: GraphPoint) = if (vertical) p.y else p.x

    /** The side of [cell] this border is on. */
    fun sideOf(cell: Rect): BorderSide = when {
        vertical && GRID_EPS > abs(cell.right - line) -> BorderSide.RIGHT
        vertical -> BorderSide.LEFT
        GRID_EPS > abs(cell.bottom - line) -> BorderSide.BOTTOM
        else -> BorderSide.TOP
    }

    /** The side of [cell] opposite this border. */
    fun oppositeSideOf(cell: Rect): BorderSide = when (sideOf(cell)) {
        BorderSide.RIGHT -> BorderSide.LEFT
        BorderSide.LEFT -> BorderSide.RIGHT
        BorderSide.BOTTOM -> BorderSide.TOP
        BorderSide.TOP -> BorderSide.BOTTOM
    }
}

/** The border [u] and [v] share, or null when they do not touch along a stretch of positive length. */
internal fun sharedBorderOf(u: Rect, v: Rect): GridShared? {
    val acrossY = min(u.bottom, v.bottom) - max(u.top, v.top)
    val acrossX = min(u.right, v.right) - max(u.left, v.left)
    return when {
        GRID_EPS < acrossY && GRID_EPS > abs(u.right - v.left) -> GridShared(true, u.right, max(u.top, v.top), min(u.bottom, v.bottom))
        GRID_EPS < acrossY && GRID_EPS > abs(u.left - v.right) -> GridShared(true, u.left, max(u.top, v.top), min(u.bottom, v.bottom))
        GRID_EPS < acrossX && GRID_EPS > abs(u.bottom - v.top) -> GridShared(false, u.bottom, max(u.left, v.left), min(u.right, v.right))
        GRID_EPS < acrossX && GRID_EPS > abs(u.top - v.bottom) -> GridShared(false, u.top, max(u.left, v.left), min(u.right, v.right))
        else -> null
    }
}

/** The direction going out of [side]. */
internal fun gridDirOf(side: BorderSide): Int = when (side) {
    BorderSide.RIGHT -> 0
    BorderSide.BOTTOM -> 1
    BorderSide.LEFT -> 2
    BorderSide.TOP -> GRID_DIRECTIONS - 1
}

/** The side whose outward direction is [dir]. */
internal fun gridSideOf(dir: Int): BorderSide = when (dir) {
    0 -> BorderSide.RIGHT
    1 -> BorderSide.BOTTOM
    2 -> BorderSide.LEFT
    else -> BorderSide.TOP
}

/** The line of [side] of [r]: a y for the top and bottom, an x for the left and right. */
internal fun gridLineOf(r: Rect, side: BorderSide): Double = when (side) {
    BorderSide.TOP -> r.top
    BorderSide.BOTTOM -> r.bottom
    BorderSide.LEFT -> r.left
    BorderSide.RIGHT -> r.right
}

/** The middle of the side of [r] that faces [dir], or the point of it in front of [at]. */
internal fun gridSideMiddle(r: Rect, dir: Int, at: GraphPoint? = null): GraphPoint = when (dir) {
    0 -> GraphPoint(r.right, at?.y ?: r.cy)
    1 -> GraphPoint(at?.x ?: r.cx, r.bottom)
    2 -> GraphPoint(r.left, at?.y ?: r.cy)
    else -> GraphPoint(at?.x ?: r.cx, r.top)
}

/**
 * The point of [outline] (a rectangle when null) in [r] on the side facing [dir], in front of [at] (the middle when
 * null); the box point when the outline has none there.
 */
internal fun gridOnOutline(r: Rect, outline: NodeOutline?, dir: Int, at: GraphPoint?): GraphPoint {
    val boxPoint = gridSideMiddle(r, dir, at)
    val along = if (0 == dir % 2) boxPoint.y else boxPoint.x
    return outline?.pointOnSide(OutlineBox(r.left, r.top, r.right - r.left, r.bottom - r.top), gridSideOf(dir), along) ?: boxPoint
}

internal fun gridSame(a: GraphPoint, b: GraphPoint) = GRID_EPS > abs(a.x - b.x) && GRID_EPS > abs(a.y - b.y)

/** [points] without repeated points and without points in the middle of a straight run. */
internal fun gridSimplify(points: List<GraphPoint>): List<GraphPoint> {
    val out = mutableListOf<GraphPoint>()
    points.forEach { p -> if (out.isEmpty() || !gridSame(out.last(), p)) out.add(p) }
    var i = 1
    while (i < out.size - 1) {
        val a = out[i - 1]
        val b = out[i]
        val c = out[i + 1]
        val straight = (GRID_EPS > abs(a.x - b.x) && GRID_EPS > abs(b.x - c.x)) || (GRID_EPS > abs(a.y - b.y) && GRID_EPS > abs(b.y - c.y))
        if (straight) out.removeAt(i) else i++
    }
    return out
}

/** Whether the horizontal or vertical segments [a]-[b] and [p]-[q] lie on one line and share a stretch. */
internal fun gridOverlap(a: GraphPoint, b: GraphPoint, p: GraphPoint, q: GraphPoint): Boolean {
    val horizontal = GRID_EPS > abs(a.y - b.y) && GRID_EPS > abs(p.y - q.y) && GRID_EPS > abs(a.y - p.y)
    val vertical = GRID_EPS > abs(a.x - b.x) && GRID_EPS > abs(p.x - q.x) && GRID_EPS > abs(a.x - p.x)
    return when {
        horizontal -> GRID_EPS < min(max(a.x, b.x), max(p.x, q.x)) - max(min(a.x, b.x), min(p.x, q.x))
        vertical -> GRID_EPS < min(max(a.y, b.y), max(p.y, q.y)) - max(min(a.y, b.y), min(p.y, q.y))
        else -> false
    }
}
