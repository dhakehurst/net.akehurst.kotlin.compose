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
 * Edge ends that share a side of a node are spaced by their end symbols: half of each symbol's width plus
 * [OrthogonalEdgeRouter.endSymbolGap], not just [OrthogonalEdgeRouter.edgeSpacing].
 * Car and Bicycle (generalisations, wide hollow triangles) and Person (no symbol) all end on Vehicle's top side;
 * L and R keep the routes off Vehicle's left and right sides.
 */
class test_RouterEndSymbolSpacing {

    private val triangle = 13.5

    private val nodes = listOf(
        RouterNode("Car", 0.0, 0.0, 60.0, 30.0, null),
        RouterNode("Bicycle", 240.0, 0.0, 60.0, 30.0, null),
        RouterNode("Person", 120.0, 0.0, 60.0, 30.0, null),
        RouterNode("Vehicle", 100.0, 200.0, 100.0, 50.0, null),
        RouterNode("L", 40.0, 190.0, 50.0, 70.0, null),
        RouterNode("R", 210.0, 190.0, 50.0, 70.0, null),
    )

    private fun route(width: Double) = OrthogonalEdgeRouter().route(
        nodes,
        listOf(
            RouterEdge("Car.g", "Car", "Vehicle", targetEndWidth = width),
            RouterEdge("Bicycle.g", "Bicycle", "Vehicle", targetEndWidth = width),
            RouterEdge("Owns", "Person", "Vehicle"),
        )
    )

    @Test
    fun ends_with_symbols_are_spaced_by_the_symbol_widths() {
        val routes = route(triangle)
        val ends = listOf("Car.g", "Owns", "Bicycle.g").map { routes.getValue(it).last() }
        ends.forEach { assertEquals(200.0, it.y, 1e-9, "end $it is not on Vehicle's top side") }
        // Car comes from the left, so it ends leftmost; Bicycle from the right.
        val xs = ends.map { it.x }
        assertEquals(xs.sorted(), xs, "ends are not in the order Car, Person, Bicycle: $xs")
        val wanted = triangle / 2.0 + 4.0
        xs.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= wanted - 1e-6, "ends $xs are closer than $wanted") }
        routes.values.forEach { r ->
            assertEquals(r[r.size - 2].x, r.last().x, 1e-9, "route $r does not come straight into Vehicle's top")
        }
    }

    @Test
    fun an_inner_end_label_gets_room_beside_its_line_and_an_outer_one_needs_none() {
        val label = GraphSize(30.0, 12.0)
        val routes = OrthogonalEdgeRouter().route(
            nodes,
            listOf(
                // Car.g is the first end on Vehicle's top: its label can go left, outside the ends.
                RouterEdge("Car.g", "Car", "Vehicle", targetEndWidth = triangle, targetLabelSize = label),
                RouterEdge("Bicycle.g", "Bicycle", "Vehicle", targetEndWidth = triangle),
                // Owns is between them: its label goes right of its line, between it and Bicycle.g.
                RouterEdge("Owns", "Person", "Vehicle", targetLabelSize = label),
            )
        )
        val (car, owns, bicycle) = listOf("Car.g", "Owns", "Bicycle.g").map { routes.getValue(it).last().x }
        assertTrue(owns - car >= triangle / 2.0 + 4.0 - 1e-6, "Car.g $car and Owns $owns are too close")
        assertTrue(30.0 > owns - car, "Car.g $car and Owns $owns are spaced for a label that goes outside")
        // 3 dp to its own line, 12 dp to the next one.
        val wanted = 3.0 + 30.0 + 12.0 + triangle / 2.0
        assertTrue(bicycle - owns >= wanted - 1e-6, "Owns $owns and Bicycle.g $bicycle leave no room for Owns' label ($wanted)")
    }

    @Test
    fun ends_without_symbols_keep_the_edge_spacing() {
        val xs = listOf("Car.g", "Owns", "Bicycle.g").map { route(0.0).getValue(it).last().x }
        assertEquals(listOf(142.0, 150.0, 158.0), xs)
    }

    @Test
    fun a_straight_edge_moved_at_one_end_keeps_the_spacing_at_its_other_end() {
        // A straight edge e from A down to B, with a symbol at each end. g leaves A's bottom just left of e and f
        // arrives at B's top just right of e, both with symbols, so both sides need spreading and moving e at one
        // side also moves its other end.
        val rect = { x: Double, y: Double, w: Double, h: Double -> OrthogonalEdgeRouter.Rect(x, y, x + w, y + h) }
        val rects = mapOf(
            "A" to rect(0.0, 0.0, 100.0, 40.0),
            "B" to rect(0.0, 200.0, 100.0, 40.0),
            "C" to rect(200.0, 100.0, 40.0, 40.0),
            "D" to rect(300.0, 300.0, 40.0, 40.0),
        )
        val routes = mapOf(
            "e" to listOf(GraphPoint(50.0, 40.0), GraphPoint(50.0, 200.0)),
            "f" to listOf(GraphPoint(200.0, 120.0), GraphPoint(55.0, 120.0), GraphPoint(55.0, 200.0)),
            "g" to listOf(GraphPoint(45.0, 40.0), GraphPoint(45.0, 80.0), GraphPoint(320.0, 80.0), GraphPoint(320.0, 300.0)),
        )
        val edges = listOf(
            RouterEdge("e", "A", "B", sourceEndWidth = triangle, targetEndWidth = triangle),
            RouterEdge("f", "C", "B", targetEndWidth = triangle),
            RouterEdge("g", "A", "D", sourceEndWidth = triangle),
        )
        val keepOut = edges.associate { e ->
            e.id to OrthogonalEdgeRouter.KeepOut(
                rects.filterKeys { it != e.sourceId && it != e.targetId }.values.toList() + rects.getValue(e.sourceId) + rects.getValue(e.targetId),
                rects.getValue(e.sourceId), rects.getValue(e.targetId), null
            )
        }
        val result = RouteSpreader(8.0, 4.0).spreadEnds(routes, edges, rects, keepOut)
        val wanted = triangle + 4.0
        val atA = abs(result.getValue("e").first().x - result.getValue("g").first().x)
        val atB = abs(result.getValue("e").last().x - result.getValue("f").last().x)
        assertTrue(atA >= wanted - 1e-6, "ends at A's bottom are $atA apart: $result")
        assertTrue(atB >= wanted - 1e-6, "ends at B's top are $atB apart: $result")
    }

    @Test
    fun last_segment_is_at_least_the_symbol_length_plus_the_gap() {
        // The usual route turns 12 (the margin) above B; with a 15.5 long symbol it must turn at least 19.5 above.
        val nodes = listOf(RouterNode("A", 0.0, 0.0, 60.0, 30.0, null), RouterNode("B", 200.0, 200.0, 60.0, 30.0, null))
        val plain = OrthogonalEdgeRouter().route(nodes, listOf(RouterEdge("e", "A", "B"))).getValue("e")
        val withSymbol = OrthogonalEdgeRouter().route(nodes, listOf(RouterEdge("e", "A", "B", targetEndWidth = triangle, targetEndLength = 15.5)))
            .getValue("e")
        fun lastLength(r: List<GraphPoint>) = abs(r[r.size - 1].x - r[r.size - 2].x) + abs(r[r.size - 1].y - r[r.size - 2].y)
        assertTrue(3 <= plain.size, "expected a bend: $plain")
        assertTrue(lastLength(withSymbol) >= 15.5 + 4.0 - 1e-6, "last segment of $withSymbol is too short")
    }
}
