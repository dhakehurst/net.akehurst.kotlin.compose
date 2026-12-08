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
import kotlin.math.sqrt

/**
 * The outline of a node or a port inside its bounding box: edge ends stop at it, and ports sit on it.
 *
 * The layout only uses the outline for this geometry. The node's content still draws the node, so it should
 * draw the same shape (for example with a Compose `Shape` of the same form).
 */
sealed interface NodeOutline {

    /** The whole bounding box (the default). */
    data object Rectangle : NodeOutline

    /** The bounding box with rounded corners; [cornerRadius] is in dp, and at most half the box's shorter side. */
    data class RoundedRectangle(val cornerRadius: Double) : NodeOutline

    /** The ellipse that fills the bounding box; a circle when the box is square. */
    data object Ellipse : NodeOutline

    /**
     * A polygon, for example a diamond or a hexagon. Each point is a fraction of the bounding box: (0, 0) is its
     * top left corner and (1, 1) its bottom right. The points are joined in order, and the last to the first.
     */
    data class Polygon(val points: List<GraphPoint>) : NodeOutline {
        init {
            require(MIN_POLYGON_POINTS <= points.size) { "A polygon outline needs at least $MIN_POLYGON_POINTS points" }
        }

        companion object {
            /** A diamond touching the middle of each side, as for a UML decision node. */
            val DIAMOND = Polygon(listOf(GraphPoint(0.5, 0.0), GraphPoint(1.0, 0.5), GraphPoint(0.5, 1.0), GraphPoint(0.0, 0.5)))
        }
    }
}

private const val OUTLINE_EPS = 1e-9
private const val MIN_POLYGON_POINTS = 3

/** A box in layout units: left, top, width and height. */
internal data class OutlineBox(val x: Double, val y: Double, val width: Double, val height: Double)

/**
 * Where a ray from [from] in the direction of [to] (extended beyond it) first meets [this] outline drawn in
 * [box], or null when it does not meet it. [from] should be outside the outline. [unitScale] converts dp
 * (the corner radius) to the units of [box]: 1 in the layout, pixels per dp in the view.
 */
internal fun NodeOutline.firstHit(box: OutlineBox, from: GraphPoint, to: GraphPoint, unitScale: Double = 1.0): GraphPoint? {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val degenerate = OUTLINE_EPS > abs(dx) && OUTLINE_EPS > abs(dy)
    val t = if (degenerate) null else rayHit(box, from, dx, dy, unitScale)
    return t?.let { GraphPoint(from.x + it * dx, from.y + it * dy) }
}

/** The t at which the ray from [from] along (dx, dy) first meets the outline, or null. */
private fun NodeOutline.rayHit(box: OutlineBox, from: GraphPoint, dx: Double, dy: Double, unitScale: Double): Double? = when (this) {
    NodeOutline.Rectangle -> rayBox(from, dx, dy, box.x, box.y, box.width, box.height)
    NodeOutline.Ellipse -> rayEllipse(from, dx, dy, box.x + box.width / 2.0, box.y + box.height / 2.0, box.width / 2.0, box.height / 2.0)
    is NodeOutline.RoundedRectangle -> {
        val r = max(0.0, min(cornerRadius * unitScale, min(box.width, box.height) / 2.0))
        val parts = listOfNotNull(
            rayBox(from, dx, dy, box.x + r, box.y, box.width - 2 * r, box.height),
            rayBox(from, dx, dy, box.x, box.y + r, box.width, box.height - 2 * r),
            rayEllipse(from, dx, dy, box.x + r, box.y + r, r, r),
            rayEllipse(from, dx, dy, box.x + box.width - r, box.y + r, r, r),
            rayEllipse(from, dx, dy, box.x + r, box.y + box.height - r, r, r),
            rayEllipse(from, dx, dy, box.x + box.width - r, box.y + box.height - r, r, r),
        )
        parts.minOrNull()
    }
    is NodeOutline.Polygon -> {
        val corners = points.map { GraphPoint(box.x + it.x * box.width, box.y + it.y * box.height) }
        // Like the other outlines, a ray that starts inside meets it at once (t = 0).
        if (insidePolygon(from, corners)) {
            0.0
        } else {
            corners.indices.mapNotNull { i -> raySegment(from, dx, dy, corners[i], corners[(i + 1) % corners.size]) }.minOrNull()
        }
    }
}

/**
 * The point of [this] outline in [box] that faces [side], at [along] (an x for top and bottom, a y for left and
 * right). Null when the outline has no point there (for example a polygon narrower than its box).
 */
internal fun NodeOutline.pointOnSide(box: OutlineBox, side: BorderSide, along: Double, unitScale: Double = 1.0): GraphPoint? {
    val margin = max(box.width, box.height) + 1.0
    val (from, to) = when (side) {
        BorderSide.TOP -> GraphPoint(along, box.y - margin) to GraphPoint(along, box.y)
        BorderSide.BOTTOM -> GraphPoint(along, box.y + box.height + margin) to GraphPoint(along, box.y + box.height)
        BorderSide.LEFT -> GraphPoint(box.x - margin, along) to GraphPoint(box.x, along)
        BorderSide.RIGHT -> GraphPoint(box.x + box.width + margin, along) to GraphPoint(box.x + box.width, along)
    }
    return firstHit(box, from, to, unitScale)
}

/** Smallest t >= 0 at which the ray enters the box (0 when it starts inside), or null. */
private fun rayBox(from: GraphPoint, dx: Double, dy: Double, x: Double, y: Double, w: Double, h: Double): Double? {
    var tMin = 0.0
    var tMax = Double.MAX_VALUE
    fun slab(o: Double, d: Double, lo: Double, hi: Double): Boolean = if (OUTLINE_EPS > abs(d)) {
        lo - OUTLINE_EPS <= o && hi + OUTLINE_EPS >= o
    } else {
        val t1 = (lo - o) / d
        val t2 = (hi - o) / d
        tMin = max(tMin, min(t1, t2))
        tMax = min(tMax, max(t1, t2))
        tMax + OUTLINE_EPS >= tMin
    }
    val hits = 0.0 <= w && 0.0 <= h && slab(from.x, dx, x, x + w) && slab(from.y, dy, y, y + h)
    return if (hits) tMin else null
}

/** Smallest t >= 0 at which the ray enters the ellipse (0 when it starts inside), or null. */
private fun rayEllipse(from: GraphPoint, dx: Double, dy: Double, cx: Double, cy: Double, rx: Double, ry: Double): Double? {
    if (OUTLINE_EPS > rx || OUTLINE_EPS > ry) return null
    // In units of the radii the ellipse is the unit circle: solve |o + t u| = 1 for the smaller t.
    val ox = (from.x - cx) / rx
    val oy = (from.y - cy) / ry
    val ux = dx / rx
    val uy = dy / ry
    val a = ux * ux + uy * uy
    val halfB = ox * ux + oy * uy
    val c = ox * ox + oy * oy - 1
    val quarterDisc = halfB * halfB - a * c
    val t = when {
        0.0 >= c -> 0.0
        0.0 > quarterDisc -> null
        else -> (-halfB - sqrt(quarterDisc)) / a
    }
    return t?.takeIf { 0.0 <= it }
}

/** Whether [p] is inside the polygon with [corners] (even-odd rule). */
private fun insidePolygon(p: GraphPoint, corners: List<GraphPoint>): Boolean {
    var inside = false
    corners.indices.forEach { i ->
        val a = corners[i]
        val b = corners[(i + 1) % corners.size]
        if ((a.y > p.y) != (b.y > p.y) && p.x < a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x)) inside = !inside
    }
    return inside
}

/** The t >= 0 at which the ray crosses the segment from [p] to [q], or null. */
private fun raySegment(from: GraphPoint, dx: Double, dy: Double, p: GraphPoint, q: GraphPoint): Double? {
    val ex = q.x - p.x
    val ey = q.y - p.y
    val denom = dx * ey - dy * ex
    if (OUTLINE_EPS > abs(denom)) return null
    val wx = p.x - from.x
    val wy = p.y - from.y
    val t = (wx * ey - wy * ex) / denom
    val s = (wx * dy - wy * dx) / denom
    return if (0.0 <= t && -OUTLINE_EPS <= s && 1.0 + OUTLINE_EPS >= s) t else null
}

/** The outline of every node and port in this graph and the graphs inside it that is not a plain rectangle. */
internal fun GraphLayoutCompoundGraph.nonRectangleOutlines(): Map<String, NodeOutline> {
    val result = mutableMapOf<String, NodeOutline>()
    fun addPorts(ports: List<GraphLayoutCompoundPort>) {
        ports.forEach { port ->
            if (NodeOutline.Rectangle != port.outline) result[port.id] = port.outline
            addPorts(port.ports)
        }
    }
    fun walk(graph: GraphLayoutCompoundGraph) {
        graph.nodes.values.forEach { node ->
            if (NodeOutline.Rectangle != node.outline) result[node.id] = node.outline
            addPorts(node.ports)
        }
        graph.children.values.forEach(::walk)
    }
    walk(this)
    return result
}
