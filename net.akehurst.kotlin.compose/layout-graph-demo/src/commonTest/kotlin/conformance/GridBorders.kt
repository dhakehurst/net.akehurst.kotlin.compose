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

import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Where the cells of GRID levels touch (formal spec part 1 v1.11): two cells of one GRID level touch where their boxes
 * share a border of positive length. H10 does not apply within half the router margin of such a shared border, and H12
 * does not hold an end to a side that is shared with a touching cell at the end's position (with a side restriction,
 * when every allowed side is shared along its whole length).
 */
internal class GridBorders(private val a: LayoutAnalysis) {

    /** A piece of [side] of a cell, from [from] to [to] along it, that a touching cell of the same level shares. */
    private class Shared(val side: BorderSide, val line: Double, val from: Double, val to: Double)

    /** The shared borders of each GRID cell, by cell id. */
    private val sharedByCell: Map<String, List<Shared>> by lazy {
        val result = mutableMapOf<String, MutableList<Shared>>()
        a.visibleLevelIds.filter { LevelStyle.GRID == a.styleOf(it) }.forEach { levelId ->
            val cells = a.nodesOfLevel(levelId)
            cells.forEach { u ->
                cells.filter { it != u }.forEach { v -> sharedSides(a.box(u), a.box(v)).forEach { result.getOrPut(u) { mutableListOf() }.add(it) } }
            }
        }
        result
    }

    /** The sides of [u] that [v] touches, with the shared part of each. */
    private fun sharedSides(u: Box, v: Box): List<Shared> {
        val acrossX = min(u.right, v.right) - max(u.left, v.left)
        val acrossY = min(u.bottom, v.bottom) - max(u.top, v.top)
        return listOfNotNull(
            Shared(BorderSide.RIGHT, u.right, max(u.top, v.top), min(u.bottom, v.bottom)).takeIf { EPS > abs(u.right - v.left) && EPS < acrossY },
            Shared(BorderSide.LEFT, u.left, max(u.top, v.top), min(u.bottom, v.bottom)).takeIf { EPS > abs(u.left - v.right) && EPS < acrossY },
            Shared(BorderSide.BOTTOM, u.bottom, max(u.left, v.left), min(u.right, v.right)).takeIf { EPS > abs(u.bottom - v.top) && EPS < acrossX },
            Shared(BorderSide.TOP, u.top, max(u.left, v.left), min(u.right, v.right)).takeIf { EPS > abs(u.top - v.bottom) && EPS < acrossX }
        )
    }

    /** Every cell of a visible GRID level, with its level. */
    private val levelOfCell: Map<String, String> by lazy {
        a.visibleLevelIds.filter { LevelStyle.GRID == a.styleOf(it) }.flatMap { levelId -> a.nodesOfLevel(levelId).map { it to levelId } }.toMap()
    }

    /** An edge between two different cells of one GRID level (part 1 v1.12): its two cells, their level, and whether they touch. */
    class GridEdge(val sourceCell: String, val targetCell: String, val levelId: String, val touching: Boolean)

    /**
     * The GRID edge [edgeId] is, when its ends are on two different cells of one GRID level (on the cells, their ports,
     * or ports on those); null otherwise.
     */
    fun gridEdge(edgeId: String): GridEdge? {
        val ends = a.ends(edgeId)?.takeUnless { (s, t) -> a.isEdge(s) || a.isEdge(t) }
        val u = ends?.let { anyCellOf(it.first) }
        val v = ends?.let { anyCellOf(it.second) }
        val cells = if (null != u && null != v && u != v) u to v else null
        return cells?.takeIf { (c, d) -> levelOfCell.getValue(c) == levelOfCell.getValue(d) }?.let { (c, d) ->
            GridEdge(c, d, levelOfCell.getValue(c), sharedSides(a.box(c), a.box(d)).isNotEmpty())
        }
    }

    /** The cells of GRID level [levelId]. */
    fun cellsOf(levelId: String): List<String> = levelOfCell.filterValues { it == levelId }.keys.sorted()

    private fun anyCellOf(endId: String): String? {
        var current = endId
        while (a.isPort(current)) current = a.portHost.getValue(current)
        return current.takeIf { it in levelOfCell }
    }

    /** The GRID cell an end is on: the end node itself, or the node a port (or a port on a port) is on; null if none. */
    fun cellOf(endId: String): String? {
        var current = endId
        while (a.isPort(current)) current = a.portHost.getValue(current)
        return current.takeIf { it in sharedByCell }
    }

    /** Whether [side] of GRID cell [cell] is shared with a touching cell at [p]'s position along that side. */
    fun isSharedAt(cell: String, side: BorderSide, p: GraphPoint): Boolean = sharedByCell[cell].orEmpty().any { s ->
        val along = if (BorderSide.LEFT == side || BorderSide.RIGHT == side) p.y else p.x
        s.side == side && s.from - EPS <= along && along <= s.to + EPS
    }

    /** Whether the whole of [side] of GRID cell [cell] is shared with touching cells. */
    fun isWhollyShared(cell: String, side: BorderSide): Boolean {
        val box = a.box(cell)
        val (from, to) = if (BorderSide.LEFT == side || BorderSide.RIGHT == side) box.top to box.bottom else box.left to box.right
        var reached = from
        sharedByCell[cell].orEmpty().filter { it.side == side }.sortedBy { it.from }.forEach { s ->
            if (s.from <= reached + EPS) reached = max(reached, s.to)
        }
        return to <= reached + EPS
    }

    /**
     * The parts of [segment] that are not within [band] of a border that GRID cell [cell] shares with a touching cell
     * (all of [segment] when [cell] is no GRID cell or shares no border).
     */
    fun outsideBands(segment: Segment, cell: String, band: Double): List<Segment> {
        val shared = sharedByCell[cell]
        if (null == shared || !(segment.isHorizontal || segment.isVertical)) return listOf(segment)
        val horizontal = segment.isHorizontal
        val fixed = if (horizontal) segment.a.y else segment.a.x
        var pieces = listOf(min(along(segment.a, horizontal), along(segment.b, horizontal)) to max(along(segment.a, horizontal), along(segment.b, horizontal)))
        shared.forEach { s ->
            val vertical = BorderSide.LEFT == s.side || BorderSide.RIGHT == s.side
            // The band as a box: the shared piece, widened by [band] on every side.
            val box = if (vertical) {
                Box(s.line - band, s.from - band, s.line + band, s.to + band)
            } else {
                Box(s.from - band, s.line - band, s.to + band, s.line + band)
            }
            val (lo, hi) = if (horizontal) box.left to box.right else box.top to box.bottom
            val (crossLo, crossHi) = if (horizontal) box.top to box.bottom else box.left to box.right
            if (fixed > crossLo + EPS && fixed < crossHi - EPS) pieces = pieces.flatMap { (f, t) -> cut(f, t, lo, hi) }
        }
        return pieces.map { (f, t) ->
            if (horizontal) Segment(GraphPoint(f, fixed), GraphPoint(t, fixed)) else Segment(GraphPoint(fixed, f), GraphPoint(fixed, t))
        }
    }

    private fun along(p: GraphPoint, horizontal: Boolean) = if (horizontal) p.x else p.y

    /** The parts of [from]..[to] outside [lo]..[hi]; a single point is kept when it is outside. */
    private fun cut(from: Double, to: Double, lo: Double, hi: Double): List<Pair<Double, Double>> = if (EPS > to - from) {
        if (from < lo || from > hi) listOf(from to to) else emptyList()
    } else {
        listOfNotNull((from to min(to, lo)).takeIf { it.second > it.first }, (max(from, hi) to to).takeIf { it.second > it.first })
    }
}
