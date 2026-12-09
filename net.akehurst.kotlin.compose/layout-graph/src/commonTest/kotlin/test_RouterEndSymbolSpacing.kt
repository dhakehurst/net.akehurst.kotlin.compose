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
    fun ends_without_symbols_keep_the_edge_spacing() {
        val xs = listOf("Car.g", "Owns", "Bicycle.g").map { route(0.0).getValue(it).last().x }
        assertEquals(listOf(142.0, 150.0, 158.0), xs)
    }
}
