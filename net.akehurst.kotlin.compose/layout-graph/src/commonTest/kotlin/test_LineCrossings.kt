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

import androidx.compose.ui.geometry.Offset
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class test_LineCrossings {

    private fun p(x: Double, y: Double) = GraphPoint(x, y)

    private fun hops(routes: Map<String, List<GraphPoint>>, size: Double = 4.0, clearance: Map<String, Pair<Double, Double>> = emptyMap()) =
        findLineHops(routes, routes.keys.sorted(), size, clearance)

    @Test
    fun horizontal_line_hops_over_vertical_line() {
        val result = hops(
            mapOf(
                "a" to listOf(p(0.0, 50.0), p(100.0, 50.0)),
                "b" to listOf(p(40.0, 0.0), p(40.0, 100.0)),
            )
        )
        assertEquals(mapOf("a" to listOf(LineHop(0, 36.0, 44.0))), result)
    }

    @Test
    fun horizontal_hops_whatever_the_draw_order() {
        val result = hops(
            mapOf(
                "a" to listOf(p(40.0, 0.0), p(40.0, 100.0)),
                "b" to listOf(p(0.0, 50.0), p(100.0, 50.0)),
            )
        )
        assertEquals(setOf("b"), result.keys)
    }

    @Test
    fun hop_is_on_the_segment_that_crosses() {
        // a: down, right, down; its middle segment crosses b.
        val result = hops(
            mapOf(
                "a" to listOf(p(0.0, 0.0), p(0.0, 50.0), p(100.0, 50.0), p(100.0, 100.0)),
                "b" to listOf(p(60.0, 0.0), p(60.0, 100.0)),
            )
        )
        assertEquals(mapOf("a" to listOf(LineHop(1, 56.0, 64.0))), result)
    }

    @Test
    fun flatter_diagonal_hops_and_a_tie_goes_to_the_later_edge() {
        val flat = hops(
            mapOf(
                "a" to listOf(p(0.0, 0.0), p(100.0, 100.0)),
                "b" to listOf(p(0.0, 60.0), p(100.0, 40.0)),
            )
        )
        assertEquals(setOf("b"), flat.keys)
        val tie = hops(
            mapOf(
                "a" to listOf(p(0.0, 0.0), p(100.0, 100.0)),
                "b" to listOf(p(0.0, 100.0), p(100.0, 0.0)),
            )
        )
        assertEquals(setOf("b"), tie.keys)
        val hop = tie.getValue("b").single()
        val middle = 50.0 * kotlin.math.sqrt(2.0)
        assertEquals(middle - 4.0, hop.start, 1e-9)
        assertEquals(middle + 4.0, hop.end, 1e-9)
    }

    @Test
    fun touching_lines_get_no_hop() {
        val result = hops(
            mapOf(
                // b ends on a (a T, as a bus branch or an edge ending on an edge).
                "a" to listOf(p(0.0, 50.0), p(100.0, 50.0)),
                "b" to listOf(p(40.0, 50.0), p(40.0, 100.0)),
                // c bends on a's line.
                "c" to listOf(p(70.0, 0.0), p(70.0, 50.0), p(90.0, 50.0)),
            )
        )
        assertEquals(emptyMap(), result)
    }

    @Test
    fun lines_on_top_of_each_other_get_no_hop() {
        val result = hops(
            mapOf(
                // A shared bus line: a and b run along the same line.
                "a" to listOf(p(0.0, 0.0), p(0.0, 50.0), p(100.0, 50.0), p(100.0, 100.0)),
                "b" to listOf(p(0.0, 0.0), p(0.0, 50.0), p(200.0, 50.0), p(200.0, 100.0)),
            )
        )
        assertEquals(emptyMap(), result)
    }

    @Test
    fun a_lines_on_a_shared_bus_line_both_hop_at_the_same_place() {
        val result = hops(
            mapOf(
                "a" to listOf(p(0.0, 0.0), p(0.0, 50.0), p(100.0, 50.0), p(100.0, 100.0)),
                "b" to listOf(p(0.0, 0.0), p(0.0, 50.0), p(200.0, 50.0), p(200.0, 100.0)),
                "c" to listOf(p(60.0, 0.0), p(60.0, 100.0)),
            )
        )
        assertEquals(mapOf("a" to listOf(LineHop(1, 56.0, 64.0)), "b" to listOf(LineHop(1, 56.0, 64.0))), result)
    }

    @Test
    fun close_hops_merge_and_others_stay_apart() {
        val verticals = listOf(40.0, 48.0, 56.0, 80.0).mapIndexed { i, x -> "v$i" to listOf(p(x, 0.0), p(x, 100.0)) }
        val result = hops(mapOf("a" to listOf(p(0.0, 50.0), p(200.0, 50.0))) + verticals)
        val rounded = result.mapValues { (_, hops) -> hops.map { LineHop(it.segmentIndex, round(it.start), round(it.end)) } }
        assertEquals(mapOf("a" to listOf(LineHop(0, 36.0, 60.0), LineHop(0, 76.0, 84.0))), rounded)
    }

    @Test
    fun hops_twelve_apart_do_not_merge() {
        val verticals = listOf(40.0, 52.0).mapIndexed { i, x -> "v$i" to listOf(p(x, 0.0), p(x, 100.0)) }
        val result = hops(mapOf("a" to listOf(p(0.0, 50.0), p(200.0, 50.0))) + verticals)
        assertEquals(2, result.getValue("a").size)
    }

    @Test
    fun no_hop_where_it_does_not_fit_or_is_too_close_to_an_end_symbol() {
        val routes = mapOf(
            // Crossing 2 from a's bend: no room for the hop.
            "a" to listOf(p(0.0, 0.0), p(0.0, 50.0), p(100.0, 50.0)),
            "b" to listOf(p(2.0, 0.0), p(2.0, 100.0)),
            // Crossing 90 from c's start, 10 from its end.
            "c" to listOf(p(0.0, 80.0), p(100.0, 80.0)),
            "d" to listOf(p(90.0, 60.0), p(90.0, 100.0)),
        )
        assertEquals(mapOf("c" to listOf(LineHop(0, 86.0, 94.0))), hops(routes))
        assertEquals(emptyMap(), hops(routes, clearance = mapOf("c" to (0.0 to 12.0))))
    }

    @Test
    fun bus_junctions_are_where_lines_go_three_ways() {
        val routes = mapOf(
            // Trunk down from (70,0) to the bus line at y = 50; branches down at x = 70, 150 and 250.
            "c1" to listOf(p(70.0, 0.0), p(70.0, 100.0)),
            "c2" to listOf(p(70.0, 0.0), p(70.0, 50.0), p(150.0, 50.0), p(150.0, 100.0)),
            "c3" to listOf(p(70.0, 0.0), p(70.0, 50.0), p(250.0, 50.0), p(250.0, 100.0)),
            // Not on the bus: crosses it, never a junction.
            "x" to listOf(p(200.0, 0.0), p(200.0, 100.0)),
        )
        val junctions = findBusJunctions(routes, listOf(listOf("c1", "c2", "c3")))
        assertEquals(setOf(p(70.0, 50.0), p(150.0, 50.0)), junctions.map { it.first }.toSet())
        assertTrue(junctions.all { "c1" == it.second })
    }

    @Test
    fun bus_junction_where_the_trunk_meets_the_middle_of_the_bus() {
        val routes = mapOf(
            "l" to listOf(p(100.0, 0.0), p(100.0, 50.0), p(0.0, 50.0), p(0.0, 100.0)),
            "r" to listOf(p(100.0, 0.0), p(100.0, 50.0), p(200.0, 50.0), p(200.0, 100.0)),
        )
        val junctions = findBusJunctions(routes, listOf(listOf("l", "r")))
        assertEquals(listOf(p(100.0, 50.0)), junctions.map { it.first })
    }

    @Test
    fun path_with_hops_rises_above_the_line() {
        listOf(LineCrossingStyle.ARC, LineCrossingStyle.V).forEach { style ->
            val path = lineWithHops(listOf(Offset(0f, 50f), Offset(100f, 50f)), listOf(LineHop(0, 36.0, 44.0)), style, 4f)
            val bounds = path.getBounds()
            assertEquals(46f, bounds.top, 0.01f, "$style top")
            assertEquals(50f, bounds.bottom, 0.01f, "$style bottom")
            val none = lineWithHops(listOf(Offset(0f, 50f), Offset(100f, 50f)), listOf(LineHop(0, 36.0, 44.0)), LineCrossingStyle.NONE, 4f)
            assertEquals(50f, none.getBounds().top, 0.01f, "NONE top")
        }
    }

    @Test
    fun path_on_a_vertical_line_hops_to_the_left() {
        val path = lineWithHops(listOf(Offset(50f, 0f), Offset(50f, 100f)), listOf(LineHop(0, 36.0, 44.0)), LineCrossingStyle.ARC, 4f)
        val bounds = path.getBounds()
        assertEquals(46f, bounds.left, 0.01f)
        assertEquals(50f, bounds.right, 0.01f)
    }
}
