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
import kotlin.math.max

/**
 * Routes the edges between two cells of one GRID (tessellated) level (formal spec part 1, H12, v1.12). Cells touch and
 * fill their container, so the [OrthogonalEdgeRouter] finds no way round them. Instead:
 *
 * - between two **touching** cells, the route runs inside the two cells: each end leaves inwards, into its own cell,
 *   and the route crosses the border the cells share ([GridTouchingRouter]);
 * - between two cells that **do not touch**, the route runs along the grid lines: on the cell borders and through the
 *   free space of the level (its padding and any room where a row is not full), never through a cell
 *   ([GridLineRouter]). Ports and port labels stay obstacles: never passed through; half the [margin] away from
 *   those of other levels where a route can keep that, and as a cost only near those of the level's own cells.
 *
 * An edge that neither way can route (for example a port on a port that sits over a touching cell) is left out of the
 * result, for the [OrthogonalEdgeRouter] to route as before.
 */
internal class GridEdgeRouter(
    /** The router margin, in dp: ports and port labels are kept half of it away; stubs into a cell are this deep. */
    private val margin: Double,
    /** Distance between routes side by side (staples between the same two cells nest this far apart). */
    private val edgeSpacing: Double,
    /** Cost of a bend along the grid lines, in dp of route length. */
    private val bendCost: Double,
    /** Extra straight run beyond an end symbol before the first bend, in dp. */
    private val endSymbolGap: Double
) {

    /** One cell of a GRID level, and its outline when that is not a rectangle. */
    class Cell(val id: String, val rect: Rect, val outline: NodeOutline? = null)

    /** A GRID level: its cells and the box its routes may use (its container's child area and padding, or for the top level, round the cells). */
    class Level(val id: String, val cells: List<Cell>, val region: Rect) {

        /** Whether [side] of [cell] is shared with a touching cell at [p]'s position along it. */
        fun isShared(cell: Cell, side: BorderSide, p: GraphPoint): Boolean = cells.any { other ->
            val s = if (other === cell) null else sharedBorderOf(cell.rect, other.rect)
            null != s && s.sideOf(cell.rect) == side && s.alongOf(p).let { a -> a >= s.from - GRID_EPS && a <= s.to + GRID_EPS }
        }

        /** Whether the whole of [side] of [cell] is shared with touching cells. */
        fun isWhollyShared(cell: Cell, side: BorderSide): Boolean {
            val vertical = BorderSide.LEFT == side || BorderSide.RIGHT == side
            val (from, to) = if (vertical) cell.rect.top to cell.rect.bottom else cell.rect.left to cell.rect.right
            var reached = from
            cells.mapNotNull { other -> if (other === cell) null else sharedBorderOf(cell.rect, other.rect) }
                .filter { it.sideOf(cell.rect) == side }
                .sortedBy { it.from }
                .forEach { s -> if (s.from <= reached + GRID_EPS) reached = max(reached, s.to) }
            return to <= reached + GRID_EPS
        }
    }

    /** A port (or a port on a port): its box, the node or port it is on, and the side of that host it is on. */
    class Port(val id: String, val rect: Rect, val hostId: String, val side: BorderSide, val outline: NodeOutline? = null)

    /** One end of an edge in a GRID level: the cell, and the port (or chain of ports, innermost first) it is on, if any. */
    class End(
        val id: String,
        val cell: Cell,
        /** The ports from the end to the cell: empty for an end on the cell itself, else the end port first. */
        val portChain: List<Port>,
        /** For an end on the cell itself that limits its sides: the sides it may use; null for any. */
        val allowedSides: List<BorderSide>?,
        /** Length of the end symbol along the edge, in dp; 0 for none. */
        val symbolLength: Double
    )

    /** An edge between two different cells of [level]. */
    class Edge(val id: String, val level: Level, val source: End, val target: End)

    /**
     * Routes [edges] among [ports] and port [labels] (by port id), touching pairs first, and returns each route from
     * source to target. Edges it cannot route are left out.
     */
    fun route(edges: List<Edge>, ports: List<Port>, labels: List<Pair<String, Rect>>): Map<String, List<GraphPoint>> {
        val result = mutableMapOf<String, List<GraphPoint>>()
        val (touching, apart) = edges.sortedBy { it.id }.partition { null != sharedBorderOf(it.source.cell.rect, it.target.cell.rect) }
        val inside = GridTouchingRouter(margin, edgeSpacing, endSymbolGap, ports)
        // Staples between the same two cells nest: the n-th one is n spacings wider and deeper.
        val indexInPair = mutableMapOf<Pair<String, String>, Int>()
        touching.forEach { e ->
            val key = minOf(e.source.cell.id, e.target.cell.id) to maxOf(e.source.cell.id, e.target.cell.id)
            val i = indexInPair[key] ?: 0
            indexInPair[key] = i + 1
            inside.route(e, i)?.let { result[e.id] = it }
        }
        val portsById = ports.associateBy { it.id }
        fun nodeOf(portId: String): String {
            var current = portId
            while (true) current = portsById[current]?.hostId ?: return current
        }
        val blockers = ports.map { GridBlocker(it.rect, nodeOf(it.id), it.id) } + labels.map { (id, rect) -> GridBlocker(rect, nodeOf(id), null) }
        val along = GridLineRouter(margin, bendCost, blockers)
        // A route keeps off the routes between the same two cells (which it would hide) where another way costs less
        // than lying on them.
        val routesOfPair = mutableMapOf<Pair<String, String>, MutableList<List<GraphPoint>>>()
        apart.forEach { e ->
            val pair = routesOfPair.getOrPut(minOf(e.source.cell.id, e.target.cell.id) to maxOf(e.source.cell.id, e.target.cell.id)) { mutableListOf() }
            along.route(e, pair.flatMap { it.zipWithNext() })?.let {
                pair.add(it)
                result[e.id] = it
            }
        }
        return result
    }
}
