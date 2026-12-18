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

/**
 * Routes an edge between two touching cells of a GRID level inside the two cells (formal spec part 1, H12, v1.12):
 * from each end a stub into its own cell, then across the border the cells share. An end on the cell itself goes on a
 * side at right angles to the shared border, near the shared corner, so the edge is a small staple over the corner.
 */
internal class GridTouchingRouter(
    private val margin: Double,
    private val edgeSpacing: Double,
    private val endSymbolGap: Double,
    /** All ports: none is crossed where it sits on the shared border. */
    private val ports: List<GridEdgeRouter.Port>
) {

    /** Where one end starts: on the outline of its node or port, any bend on its way in, and where its stub into the cell ends. */
    private class Start(val point: GraphPoint, val stub: GraphPoint, val via: GraphPoint? = null)

    /** The route of [e]; [index] nests edges between the same two cells. Null when one end cannot get into its cell. */
    fun route(e: GridEdgeRouter.Edge, index: Int): List<GraphPoint>? {
        val shared = sharedBorderOf(e.source.cell.rect, e.target.cell.rect)
        val spread = index * edgeSpacing
        val s = shared?.let { start(e.source, it, e.target, spread) }
        val t = shared?.let { start(e.target, it, e.source, spread) }
        return if (null == shared || null == s || null == t) {
            null
        } else {
            val c = crossingAlong(shared, s, t, spread)
            val su = shared.at(shared.acrossOf(s.stub), c)
            val tv = shared.at(shared.acrossOf(t.stub), c)
            gridSimplify(listOfNotNull(s.point, s.via, s.stub, su, tv, t.stub, t.via, t.point))
        }
    }

    /** How deep a stub goes into a cell of [depth] across, for an end symbol of [symbolLength]. */
    private fun stubDepth(symbolLength: Double, spread: Double, depth: Double): Double {
        val wanted = max(margin, if (0.0 < symbolLength) symbolLength + endSymbolGap else 0.0) + spread
        return min(wanted, depth / 2.0)
    }

    private fun start(end: GridEdgeRouter.End, shared: GridShared, other: GridEdgeRouter.End, spread: Double): Start? {
        val port = end.portChain.firstOrNull()
        return if (null == port) cellStart(end, shared, other, spread) else portStart(end, port, spread)
    }

    /** An end on a port: it leaves along the port's side normal, in the direction that points into the cell. */
    private fun portStart(end: GridEdgeRouter.End, port: GridEdgeRouter.Port, spread: Double): Start? {
        val cell = end.cell.rect
        val outward = gridDirOf(port.side)
        val centre = GraphPoint(port.rect.cx, port.rect.cy)
        // Into the cell along the normal of the port's own side (for a port on a port, its side on its host port).
        val towardCell = if (0 == outward % 2) cell.cx - centre.x else cell.cy - centre.y
        val sign = if (0 == outward % 2) GRID_DX[outward] else GRID_DY[outward]
        val dir = if (0.0 < towardCell * sign) outward else (outward + 2) % GRID_DIRECTIONS
        val point = gridOnOutline(port.rect, port.outline, dir, centre)
        val length = stubDepth(end.symbolLength, spread, if (0 == dir % 2) cell.right - cell.left else cell.bottom - cell.top)
        val stub = GraphPoint(point.x + GRID_DX[dir] * length, point.y + GRID_DY[dir] * length)
        return if (cell.containsStrict(stub.x, stub.y, GRID_EPS)) Start(point, stub) else intoCell(end, point, stub, dir, length)
    }

    /**
     * A port on a port can sit outside its cell: from its stub, on into the cell along the normal of the outer port's
     * side. Null when that does not reach inside the cell.
     */
    private fun intoCell(end: GridEdgeRouter.End, point: GraphPoint, stub: GraphPoint, dir: Int, length: Double): Start? {
        val cell = end.cell.rect
        val inward = (gridDirOf(end.portChain.last().side) + 2) % GRID_DIRECTIONS
        val inside = when (inward) {
            0 -> GraphPoint(cell.left + length, stub.y)
            1 -> GraphPoint(stub.x, cell.top + length)
            2 -> GraphPoint(cell.right - length, stub.y)
            else -> GraphPoint(stub.x, cell.bottom - length)
        }
        val bend = if (0 == dir % 2) GraphPoint(inside.x, point.y) else GraphPoint(point.x, inside.y)
        return Start(point, inside, via = bend).takeIf { cell.containsStrict(inside.x, inside.y, GRID_EPS) && cell.containsClosed(bend, GRID_EPS) }
    }

    /**
     * An end on the cell itself: on a side at right angles to the shared border, near the shared corner (a side the
     * end may use, when it limits them), with a stub straight into the cell. Null when it may use none of the sides.
     */
    private fun cellStart(end: GridEdgeRouter.End, shared: GridShared, other: GridEdgeRouter.End, spread: Double): Start? {
        val cell = end.cell.rect
        val sidesAcross = if (shared.vertical) listOf(BorderSide.TOP, BorderSide.BOTTOM) else listOf(BorderSide.LEFT, BorderSide.RIGHT)
        // The side of the other end's port, when it is on one of these; else the first.
        val preferred = other.portChain.lastOrNull()?.side?.takeIf { it in sidesAcross }
        val ranked = listOfNotNull(preferred) + sidesAcross + shared.sideOf(cell) + shared.oppositeSideOf(cell)
        return ranked.distinct().firstOrNull { null == end.allowedSides || it in end.allowedSides }?.let { side ->
            val inward = (gridDirOf(side) + 2) % GRID_DIRECTIONS
            val stubLength = stubDepth(end.symbolLength, spread, if (0 == inward % 2) cell.right - cell.left else cell.bottom - cell.top)
            val point = cellPoint(end, side, side in sidesAcross, shared, spread)
            Start(point, GraphPoint(point.x + GRID_DX[inward] * stubLength, point.y + GRID_DY[inward] * stubLength))
        }
    }

    /** Where an end on the cell itself meets [side] ([across] the shared border or not). */
    private fun cellPoint(end: GridEdgeRouter.End, side: BorderSide, across: Boolean, shared: GridShared, spread: Double): GraphPoint {
        val cell = end.cell.rect
        return when {
            // A curved or slanted outline is only sure to reach its box in the middle of a side.
            null != end.cell.outline -> gridOnOutline(cell, end.cell.outline, gridDirOf(side), GraphPoint(cell.cx, cell.cy))
            across -> {
                // Beside the shared corner: the cell's own side of the shared border, [margin] (plus the spread) in from it.
                val sideLength = if (shared.vertical) cell.right - cell.left else cell.bottom - cell.top
                val fromBorder = min(margin + spread, sideLength / 2.0)
                val sign = if (shared.acrossOf(GraphPoint(cell.cx, cell.cy)) < shared.line) -1.0 else 1.0
                shared.at(shared.line + sign * fromBorder, gridLineOf(cell, side))
            }
            else -> {
                // On the shared side, or the side opposite it: near the start of the shared stretch.
                val along = shared.from + min(margin + spread, (shared.to - shared.from) / QUARTER)
                gridSideMiddle(cell, gridDirOf(side), shared.at(0.0, along))
            }
        }
    }

    /**
     * Where along the shared border the route crosses it: where one stub already is when that is on the border
     * (fewest bends), else the middle of the border; kept a spacing in from its ends, clear of ports on it, and away
     * from an end on the shared border itself.
     */
    private fun crossingAlong(shared: GridShared, s: Start, t: Start, spread: Double): Double {
        val inset = min(margin, (shared.to - shared.from) / 2.0)
        val lo = shared.from + inset
        val hi = shared.to - inset
        fun clamp(a: Double) = if (lo > hi) (shared.from + shared.to) / 2.0 else a.coerceIn(lo, hi)
        val onBorder = ports.filter { p ->
            shared.acrossOf(GraphPoint(p.rect.left, p.rect.top)) < shared.line - GRID_EPS &&
                shared.acrossOf(GraphPoint(p.rect.right, p.rect.bottom)) > shared.line + GRID_EPS
        }.map { p -> shared.alongOf(GraphPoint(p.rect.left, p.rect.top)) to shared.alongOf(GraphPoint(p.rect.right, p.rect.bottom)) }
        val endsOnBorder = listOf(s.point, t.point).filter { GRID_EPS > abs(shared.acrossOf(it) - shared.line) }.map { shared.alongOf(it) }
        fun clear(a: Double) = onBorder.none { (f, to) -> a > f - edgeSpacing / 2.0 && a < to + edgeSpacing / 2.0 } &&
            endsOnBorder.none { abs(it - a) < edgeSpacing }
        val middle = (shared.from + shared.to) / 2.0 + spread
        val candidates = listOf(shared.alongOf(s.stub), shared.alongOf(t.stub), middle).map(::clamp) +
            (1 until CROSSING_TRIES).map { clamp(shared.from + (shared.to - shared.from) * it / CROSSING_TRIES) }
        return candidates.firstOrNull(::clear) ?: clamp(middle)
    }

    private companion object {
        /** An end on the shared side starts at most a quarter of the way along it. */
        const val QUARTER = 4.0

        /** Where no stub's position is clear, the crossing tries the border at these many equal steps. */
        const val CROSSING_TRIES = 8
    }
}
