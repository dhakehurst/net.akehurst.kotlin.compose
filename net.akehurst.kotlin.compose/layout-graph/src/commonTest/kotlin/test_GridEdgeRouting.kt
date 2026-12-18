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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Edges between cells of a GRID (tessellated) level: inside touching cells, along the grid lines otherwise (spec H12 v1.12). */
class test_GridEdgeRouting {

    private val eps = 1e-6

    private class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
        fun holds(p: GraphPoint, e: Double) = p.x >= left - e && p.x <= right + e && p.y >= top - e && p.y <= bottom + e
        fun hasInside(p: GraphPoint, e: Double) = p.x > left + e && p.x < right - e && p.y > top + e && p.y < bottom - e
    }

    private fun box(result: CompoundLayoutResult, id: String) =
        result.nodeLayoutsById.getValue(id).let { Box(it.globalX, it.globalY, it.globalX + it.width, it.globalY + it.height) }

    private fun middle(p: GraphPoint, q: GraphPoint) = GraphPoint((p.x + q.x) / 2, (p.y + q.y) / 2)

    /** A container holding [cells] (equal size) in a GRID level, with [edges] (id to source, target) between them. */
    private fun layout(
        cells: List<GraphLayoutCompoundNode>,
        edges: List<Triple<String, String, String>>,
        routing: EdgeRouting = EdgeRouting.RECTILINEAR
    ): CompoundLayoutResult {
        val root = GraphLayoutCompoundGraph(id = "root")
        root.nodes["grid"] = GraphLayoutCompoundNode(id = "grid")
        val grid = GraphLayoutCompoundGraph(id = "grid", childLayout = TessellateChildLayout)
        cells.forEach { grid.nodes[it.id] = it }
        edges.forEach { (id, s, t) -> grid.edges[id] = GraphLayoutCompoundEdge(id = id, sourceId = s, targetId = t) }
        root.children[grid.id] = grid
        return CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "grid_edges", root = root, routing = routing))
    }

    private fun cell(id: String, ports: List<GraphLayoutCompoundPort> = emptyList()) =
        GraphLayoutCompoundNode(id = id, widthHint = 120.0, heightHint = 80.0, ports = ports)

    /** Whether the axis-aligned segment [a]-[b] is covered by the union of [boxes]. */
    private fun covered(a: GraphPoint, b: GraphPoint, boxes: List<Box>): Boolean {
        val n = 64
        return (0..n).all { i ->
            val t = i.toDouble() / n
            val p = GraphPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            boxes.any { it.holds(p, eps) }
        }
    }

    /** Whether the segment [a]-[b] passes through the inside of [box]. */
    private fun through(a: GraphPoint, b: GraphPoint, box: Box): Boolean {
        val n = 64
        return (1 until n).any { i ->
            val t = i.toDouble() / n
            box.hasInside(GraphPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t), eps)
        }
    }

    @Test
    fun edge_between_touching_cells_runs_inside_them_and_crosses_their_shared_border() {
        listOf(EdgeRouting.RECTILINEAR, EdgeRouting.BUS).forEach { routing ->
            val result = layout(listOf(cell("a"), cell("b")), listOf(Triple("e", "a", "b")), routing)
            val a = box(result, "a")
            val b = box(result, "b")
            assertEquals(a.right, b.left, 1e-6, "the cells touch")
            val route = result.edgeRoutesByEdgeId.getValue("e")
            route.zipWithNext().forEach { (p, q) ->
                assertTrue(abs(p.x - q.x) < eps || abs(p.y - q.y) < eps, "$routing: orthogonal: $route")
                assertTrue(covered(p, q, listOf(a, b)), "$routing: inside the two cells: $route")
            }
            // Each end leaves inwards, into its own cell.
            assertTrue(a.hasInside(route[1], eps) || a.hasInside(middle(route[0], route[1]), eps), "$routing: leaves a inwards: $route")
            val last = route.size - 1
            assertTrue(b.hasInside(middle(route[last], route[last - 1]), eps), "$routing: enters b from inside: $route")
            // It crosses the shared border once.
            assertEquals(1, route.zipWithNext().count { (p, q) -> min(p.x, q.x) < a.right - eps && max(p.x, q.x) > a.right + eps }, "$routing: $route")
        }
    }

    @Test
    fun edges_between_the_same_touching_cells_nest_apart() {
        val result = layout(listOf(cell("a"), cell("b")), listOf(Triple("e1", "a", "b"), Triple("e2", "b", "a")))
        val r1 = result.edgeRoutesByEdgeId.getValue("e1")
        val r2 = result.edgeRoutesByEdgeId.getValue("e2")
        val crossing1 = r1.zipWithNext().first { (p, q) -> abs(p.y - q.y) < eps && abs(p.x - q.x) > eps }.first.y
        val crossing2 = r2.zipWithNext().first { (p, q) -> abs(p.y - q.y) < eps && abs(p.x - q.x) > eps }.first.y
        assertTrue(abs(crossing1 - crossing2) >= 8.0 - eps, "staples apart: $r1 $r2")
    }

    @Test
    fun port_end_between_touching_cells_leaves_along_its_normal_into_its_cell() {
        val result = layout(
            listOf(cell("a", listOf(GraphLayoutCompoundPort(id = "pa", side = BorderSide.TOP))), cell("b")),
            listOf(Triple("e", "pa", "b"))
        )
        val route = result.edgeRoutesByEdgeId.getValue("e")
        val pa = box(result, "pa")
        assertTrue(abs(route[0].x - route[1].x) < eps && route[1].y > route[0].y, "leaves downwards, into a: $route")
        assertTrue(abs(route[0].y - pa.bottom) < eps, "starts on the port's inner face: $route")
    }

    @Test
    fun edge_between_cells_that_do_not_touch_runs_along_the_grid_lines() {
        // 3 x 3 grid: a and i are diagonally opposite, e is in the middle.
        val ids = listOf("a", "b", "c", "d", "e", "f", "g", "h", "i")
        listOf(EdgeRouting.RECTILINEAR, EdgeRouting.BUS).forEach { routing ->
            val result = layout(ids.map { cell(it) }, listOf(Triple("x", "a", "i"), Triple("y", "b", "h")), routing)
            val container = box(result, "grid")
            listOf("x", "y").forEach { edgeId ->
                val route = result.edgeRoutesByEdgeId.getValue(edgeId)
                route.zipWithNext().forEach { (p, q) ->
                    assertTrue(abs(p.x - q.x) < eps || abs(p.y - q.y) < eps, "$routing: orthogonal: $route")
                    ids.forEach { id -> assertTrue(!through(p, q, box(result, id)), "$routing: $edgeId runs through cell $id: $route") }
                    assertTrue(covered(p, q, listOf(container)), "$routing: inside the container: $route")
                }
            }
        }
    }

    /** Whether the axis-aligned segments [a]-[b] and [c]-[d] lie on one line and share a stretch. */
    private fun overlap(a: GraphPoint, b: GraphPoint, c: GraphPoint, d: GraphPoint): Boolean {
        val bothHorizontal = abs(a.y - b.y) < eps && abs(c.y - d.y) < eps && abs(a.y - c.y) < eps
        val bothVertical = abs(a.x - b.x) < eps && abs(c.x - d.x) < eps && abs(a.x - c.x) < eps
        return when {
            bothHorizontal -> min(max(a.x, b.x), max(c.x, d.x)) - max(min(a.x, b.x), min(c.x, d.x)) > eps
            bothVertical -> min(max(a.y, b.y), max(c.y, d.y)) - max(min(a.y, b.y), min(c.y, d.y)) > eps
            else -> false
        }
    }

    @Test
    fun edges_between_cells_that_do_not_touch_do_not_lie_on_each_other() {
        // 3 x 2 grid (a b c / d e f): two a-c edges, two a-f edges, and d-f, c-d, d-c. The padding has room for few lanes.
        val ids = listOf("a", "b", "c", "d", "e", "f")
        val edges = listOf(
            Triple("ac1", "a", "c"), Triple("ac2", "a", "c"), Triple("af1", "a", "f"), Triple("af2", "a", "f"),
            Triple("df", "d", "f"), Triple("cd", "c", "d"), Triple("dc", "d", "c")
        )
        listOf(EdgeRouting.RECTILINEAR, EdgeRouting.BUS).forEach { routing ->
            val result = layout(ids.map { cell(it) }, edges, routing)
            val routes = edges.map { it.first to result.edgeRoutesByEdgeId.getValue(it.first) }
            // Edges between the same two cells share no stretch; no two routes are the same, either way round.
            listOf("ac1" to "ac2", "af1" to "af2").forEach { (id1, id2) ->
                val r1 = result.edgeRoutesByEdgeId.getValue(id1)
                val r2 = result.edgeRoutesByEdgeId.getValue(id2)
                val shared = r1.zipWithNext().any { (a, b) -> r2.zipWithNext().any { (c, d) -> overlap(a, b, c, d) } }
                assertTrue(!shared, "$routing: $id1 $r1 lies on $id2 $r2")
            }
            routes.forEachIndexed { i, (id1, r1) ->
                routes.drop(i + 1).forEach { (id2, r2) ->
                    assertTrue(r1 != r2 && r1 != r2.reversed(), "$routing: $id1 and $id2 have the same route $r1")
                }
            }
        }
    }
}
