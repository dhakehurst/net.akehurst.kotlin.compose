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

/** A port or port label as an obstacle: its box, the node it is on, and the port's id (null for a label). */
internal class GridBlocker(val rect: Rect, val nodeId: String, val portId: String?)

/**
 * Routes an edge between two cells of a GRID level that do not touch along the grid lines (formal spec part 1, H12,
 * v1.12): a cheapest path (length and bends, [GridLineSearch]) over the lines of the cell borders, the cell centres,
 * the end points and the middle of the free space, through no cell and through no port or port label. It keeps half
 * the [margin] from the ports and port labels of other nodes where it can, and passes those of the level's cells closer
 * only at a cost (part 1 v1.13). Routes may share a line: spreading them, or a cost for sharing,
 * gave more crossings (tier 1) for few fewer lane conflicts (tier 2). Only the routes between the same two cells, which
 * would hide each other, are avoided at a cost.
 */
internal class GridLineRouter(
    private val margin: Double,
    private val bendCost: Double,
    /** Ports and port labels, which routes keep clear of. */
    private val blockers: List<GridBlocker>
) {

    /** The route of [e], keeping off the [avoid] segments where it can, or null where there is no path. */
    fun route(e: GridEdgeRouter.Edge, avoid: List<Pair<GraphPoint, GraphPoint>> = emptyList()): List<GraphPoint>? {
        val level = e.level
        val source = terminals(e.source, level)
        val target = terminals(e.target, level)
        val own = (e.source.portChain + e.target.portChain).map { it.id }.toSet()
        val others = blockers.filter { null == it.portId || it.portId !in own }
        val cells = level.cells.map { it.id }.toSet()
        val (ofCells, ofOthers) = others.partition { it.nodeId in cells }
        val blocked = others.map { it.rect }
        val clear = blocked.map { it.inflate(margin / 2.0) }
        val clearOfOthers = ofOthers.map { it.rect.inflate(margin / 2.0) }
        val clearOfCells = ofCells.map { it.rect.inflate(margin / 2.0) }
        val path = if (null == source || null == target) {
            null
        } else {
            val (xs, ys) = gridLines(level, source + target)
            // Half the margin from ports and port labels of other nodes, at a cost near those of the level's cells; where
            // that leaves no way, as close as needed to any, but not through them.
            GridLineSearch(xs, ys, level, blocked + clearOfOthers, clearOfCells, bendCost, avoid).find(source, target)
                ?: GridLineSearch(xs, ys, level, blocked, clear, bendCost, avoid).find(source, target)
        }
        return path?.let {
            // An end on a curved or slanted outline starts there, straight in line with its first step.
            val first = source?.firstOrNull { t -> gridSame(t.point, path.first()) }?.lead
            val last = target?.firstOrNull { t -> gridSame(t.point, path.last()) }?.lead
            gridSimplify(listOfNotNull(first) + path + listOfNotNull(last))
        }
    }

    /**
     * The x and the y of the grid lines: cell borders and centres, the [terminals], the middle of the free space
     * between the outermost cells and the region's border, and the middle of each gap between cells that do not quite
     * touch (a node smaller than its cell); inside the region, sorted, without repeats.
     */
    private fun gridLines(level: GridEdgeRouter.Level, terminals: List<GridTerminal>): Pair<DoubleArray, DoubleArray> {
        val xs = mutableSetOf<Double>()
        val ys = mutableSetOf<Double>()
        level.cells.forEach { c ->
            xs.addAll(listOf(c.rect.left, c.rect.right, c.rect.cx))
            ys.addAll(listOf(c.rect.top, c.rect.bottom, c.rect.cy))
        }
        terminals.forEach {
            xs.add(it.point.x)
            ys.add(it.point.y)
        }
        val cells = level.cells.map { it.rect }
        xs.addAll(listOf((level.region.left + cells.minOf { it.left }) / 2.0, (cells.maxOf { it.right } + level.region.right) / 2.0))
        ys.addAll(listOf((level.region.top + cells.minOf { it.top }) / 2.0, (cells.maxOf { it.bottom } + level.region.bottom) / 2.0))
        withGapMiddles(xs, cells.map { it.left to it.right })
        withGapMiddles(ys, cells.map { it.top to it.bottom })
        val r = level.region
        return sortedDistinct(xs.filter { it >= r.left - GRID_EPS && it <= r.right + GRID_EPS }) to
            sortedDistinct(ys.filter { it >= r.top - GRID_EPS && it <= r.bottom + GRID_EPS })
    }

    /** Adds to [lines] the middle between each end of an extent in [extents] and the nearest start after it. */
    private fun withGapMiddles(lines: MutableSet<Double>, extents: List<Pair<Double, Double>>) {
        val starts = extents.map { it.first }.sorted()
        extents.map { it.second }.distinct().forEach { end ->
            val next = starts.firstOrNull { it > end + GRID_EPS }
            if (null != next) lines.add((end + next) / 2.0)
        }
    }

    private fun sortedDistinct(values: List<Double>): DoubleArray {
        val out = mutableListOf<Double>()
        values.sorted().forEach { if (out.isEmpty() || GRID_EPS < it - out.last()) out.add(it) }
        return out.toDoubleArray()
    }

    /**
     * Where an end can start and how it may leave: an end on a port as [portTerminals]; an end on the cell starts at
     * a point of its border (of an allowed side, leaving straight out where that side is free). Null for an end this
     * router does not take (a port on a port over a touching cell).
     */
    private fun terminals(end: GridEdgeRouter.End, level: GridEdgeRouter.Level): List<GridTerminal>? {
        val port = end.portChain.firstOrNull()
        val outline = end.cell.outline
        return when {
            null != port -> portTerminals(end, port, level)
            null != outline -> outlinedCellTerminals(end, outline, level)
            else -> cellTerminals(end, level)
        }
    }

    /**
     * An end on a curved or slanted outline: straight out of the middle of a free side, from the outline; where every
     * such side is shared, along the border from the middle of one.
     */
    private fun outlinedCellTerminals(end: GridEdgeRouter.End, outline: NodeOutline, level: GridEdgeRouter.Level): List<GridTerminal> {
        val cell = end.cell.rect
        val sides = end.allowedSides ?: BorderSide.entries
        val free = sides.filter { !level.isShared(end.cell, it, gridSideMiddle(cell, gridDirOf(it))) }
        return free.ifEmpty { sides }.map { side ->
            val d = gridDirOf(side)
            GridTerminal(gridSideMiddle(cell, d), if (free.isEmpty()) alongBorder(d) else listOf(d), gridOnOutline(cell, outline, d, null))
        }
    }

    /**
     * An end on a rectangular cell: out of the middle of a free side, or of where a line crosses it, on its free
     * stretches (an end free to use any side may also run off along the border, at the cost of a bend); where every
     * allowed side is shared with touching cells, along the border (part 1 v1.11, H12 exemption).
     */
    private fun cellTerminals(end: GridEdgeRouter.End, level: GridEdgeRouter.Level): List<GridTerminal> {
        val cell = end.cell.rect
        val sides = end.allowedSides ?: BorderSide.entries
        val any = (0 until GRID_DIRECTIONS).toList()
        val straightOut = sides.filter { !level.isWhollyShared(end.cell, it) }.flatMap { side ->
            val d = gridDirOf(side)
            sidePoints(cell, side, level).filter { !level.isShared(end.cell, side, it) }.map { p ->
                if (null == end.allowedSides) GridTerminal(p, any, preferred = d) else GridTerminal(p, listOf(d))
            }
        }
        return straightOut.ifEmpty { sides.flatMap { side -> sidePoints(cell, side, level).map { GridTerminal(it, any) } } }
    }

    /** The two directions along a border whose outward direction is [outward]. */
    private fun alongBorder(outward: Int): List<Int> = if (0 == outward % 2) listOf(1, GRID_DIRECTIONS - 1) else listOf(0, 2)

    /**
     * Where an end on [port] starts: out of the port's outer face along its side normal. Where the port is inside its
     * cell's box (on a curved outline, or placed inside), the route first runs out to the cell's border; where the
     * border is shared with a touching cell there, it goes on along the border (H12 exemption), from where the border
     * meets the port when the port sits across it. Null where neither works (a port lying in a touching cell).
     */
    private fun portTerminals(end: GridEdgeRouter.End, port: GridEdgeRouter.Port, level: GridEdgeRouter.Level): List<GridTerminal>? {
        val outward = gridDirOf(port.side)
        val face = gridOnOutline(port.rect, port.outline, outward, null)
        val line = gridLineOf(end.cell.rect, port.side)
        val horizontalSide = 1 == outward % 2
        // How far the face is beyond the border, outwards (negative: inside the box).
        val beyond = ((if (horizontalSide) face.y else face.x) - line) * (if (0 == outward || 1 == outward) 1.0 else -1.0)
        val exit = if (horizontalSide) GraphPoint(face.x, line) else GraphPoint(line, face.y)
        val shared = level.isShared(end.cell, port.side, exit)
        return when {
            // A port on a port on another side of its host: straight out.
            1 < end.portChain.size && port.side != end.portChain.last().side -> listOf(GridTerminal(face, listOf(outward)))
            !shared && -GRID_EPS <= beyond -> listOf(GridTerminal(face, listOf(outward)))
            !shared -> listOf(GridTerminal(exit, listOf(outward), face))
            -GRID_EPS > beyond -> listOf(GridTerminal(exit, alongBorder(outward), face))
            else -> acrossBorderTerminals(end, port, line, horizontalSide, outward)
        }
    }

    /** A port sitting across a shared border: along the border from where it meets the port. Null when the port does not sit across it. */
    private fun acrossBorderTerminals(
        end: GridEdgeRouter.End,
        port: GridEdgeRouter.Port,
        line: Double,
        horizontalSide: Boolean,
        outward: Int
    ): List<GridTerminal>? {
        val (lo, hi) = if (horizontalSide) port.rect.top to port.rect.bottom else port.rect.left to port.rect.right
        return if (line <= lo + GRID_EPS || line >= hi - GRID_EPS || 1 < end.portChain.size) {
            null
        } else {
            alongBorder(outward).map { d ->
                val p = gridSideMiddle(port.rect, d)
                GridTerminal(if (horizontalSide) GraphPoint(p.x, line) else GraphPoint(line, p.y), listOf(d))
            }
        }
    }

    /** The middle of [side] of [cell], and the points where the borders and centre lines of the other cells cross it. */
    private fun sidePoints(cell: Rect, side: BorderSide, level: GridEdgeRouter.Level): List<GraphPoint> {
        val vertical = BorderSide.LEFT == side || BorderSide.RIGHT == side
        val line = gridLineOf(cell, side)
        val (from, to) = if (vertical) cell.top to cell.bottom else cell.left to cell.right
        val alongs = mutableSetOf((from + to) / 2.0)
        level.cells.forEach { c ->
            val values = if (vertical) listOf(c.rect.top, c.rect.cy, c.rect.bottom) else listOf(c.rect.left, c.rect.cx, c.rect.right)
            values.filter { it > from + GRID_EPS && it < to - GRID_EPS }.forEach { alongs.add(it) }
        }
        return alongs.sorted().map { if (vertical) GraphPoint(line, it) else GraphPoint(it, line) }
    }
}
