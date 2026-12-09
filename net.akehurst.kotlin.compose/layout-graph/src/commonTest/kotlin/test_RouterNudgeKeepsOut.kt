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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spreading shared segments apart must not move a segment into a node, the edge's own target included.
 * Three edges leave Car's bottom side at the same point; one of them turns into Engine just beside that line.
 */
class test_RouterNudgeKeepsOut {

    private val e = 1e-6

    private fun routes(carX: Double, carWidth: Double): Pair<List<RouterNode>, Map<String, List<GraphPoint>>> {
        val nodes = listOf(
            RouterNode("Car", carX, 0.0, carWidth, 34.0, null),
            RouterNode("Engine", 219.9, 191.2, 99.2, 49.6, null),
            RouterNode("Vehicle", 100.0, 120.0, 40.0, 30.0, null),
            RouterNode("Colour", 60.0, 75.0, 40.0, 30.0, null),
        )
        val bottom = EdgeEndAnchor(GraphPoint(215.0, 34.0), BorderSide.BOTTOM)
        val edges = listOf(
            RouterEdge("CarEngine", "Car", "Engine", sourceAnchor = bottom),
            RouterEdge("Car.g", "Car", "Vehicle", sourceAnchor = bottom),
            RouterEdge("Car.ir", "Car", "Colour", sourceAnchor = bottom),
        )
        return nodes to OrthogonalEdgeRouter().route(nodes, edges)
    }

    private fun crossesInside(a: GraphPoint, b: GraphPoint, n: RouterNode): Boolean {
        val left = n.x
        val right = n.x + n.width
        val top = n.y
        val bottom = n.y + n.height
        return if (abs(a.y - b.y) < e) {
            a.y > top + e && a.y < bottom - e && minOf(right, maxOf(a.x, b.x)) - maxOf(left, minOf(a.x, b.x)) > e
        } else {
            a.x > left + e && a.x < right - e && minOf(bottom, maxOf(a.y, b.y)) - maxOf(top, minOf(a.y, b.y)) > e
        }
    }

    private fun assertKeptOut(nodes: List<RouterNode>, routes: Map<String, List<GraphPoint>>) {
        routes.forEach { (id, route) ->
            route.zipWithNext().forEach { (a, b) ->
                nodes.forEach { n -> assertTrue(!crossesInside(a, b, n), "$id segment $a -> $b runs inside ${n.id}: $route") }
            }
        }
        val engine = nodes.first { "Engine" == it.id }
        val end = routes.getValue("CarEngine").last()
        assertTrue(abs(end.x - engine.x) < e || abs(end.y - engine.y) < e, "CarEngine ends at $end, not on Engine's left or top side")
        val starts = routes.values.map { it.first() }
        assertEquals(3, starts.map { it.x }.distinct().size, "the three edges leave Car at different points: $starts")
        starts.forEach { assertEquals(34.0, it.y, 1e-9, "start $it is not on Car's bottom side") }
    }

    @Test
    fun spread_segments_stay_out_of_the_target() {
        val (nodes, routes) = routes(165.0, 100.0)
        assertKeptOut(nodes, routes)
        // The group moves left by one spacing. Car.ir turns left first, so it is leftmost; CarEngine turns right.
        assertEquals(listOf(199.0, 207.0, 215.0), listOf("Car.ir", "Car.g", "CarEngine").map { routes.getValue(it).first().x })
    }

    @Test
    fun spread_segments_change_order_when_the_source_side_is_too_short_to_shift() {
        val (nodes, routes) = routes(200.0, 30.0)
        assertKeptOut(nodes, routes)
        routes.values.forEach { r -> assertTrue(r.first().x in 200.0..230.0, "route $r does not start on Car") }
    }
}
