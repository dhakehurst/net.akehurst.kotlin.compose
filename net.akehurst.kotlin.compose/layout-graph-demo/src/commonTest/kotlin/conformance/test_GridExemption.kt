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
import net.akehurst.kotlin.compose.layout.graph.FlowSide
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The GRID exemptions of H10 and H12 (formal spec part 1 v1.11) on hand-made layouts: cells A and B of a GRID level,
 * 50 x 50 each, touch along x = 50 unless a gap parts them; E is a cell far away. The router margin is 12.
 */
class test_GridExemption {

    private fun layout(gap: Double, portSide: BorderSide? = null): HandLayout {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        h.node("A", 0.0, 0.0, 50.0, 50.0, ports = listOfNotNull(portSide?.let { GraphLayoutCompoundPort("p") }))
        h.node("B", 50.0 + gap, 0.0, 50.0, 50.0)
        h.node("E", 200.0, 0.0, 20.0, 20.0)
        when (portSide) {
            null -> h.edge("e", "A", "E", 50.0 to 10.0, 50.0 to -20.0, 210.0 to -20.0, 210.0 to 0.0)
            BorderSide.RIGHT -> {
                h.port("p", "A", 47.0, 22.0, side = portSide)
                // Along the cell border from where it meets the port: v1.12 lets no route between cells run through one.
                h.edge("e", "p", "E", 50.0 to 25.0, 50.0 to -20.0, 210.0 to -20.0, 210.0 to 0.0)
            }
            else -> {
                h.port("p", "A", 22.0, -3.0, side = portSide)
                h.edge("e", "p", "E", 25.0 to -3.0, 40.0 to -3.0, 40.0 to -20.0, 210.0 to -20.0, 210.0 to 0.0)
            }
        }
        return h
    }

    private fun violations(id: String, h: HandLayout) = HardConstraints.all.getValue(id)(h.analysis())

    @Test
    fun H10_a_route_may_run_along_a_border_shared_with_a_touching_cell() {
        val v = violations("H10", layout(gap = 0.0))
        assertTrue(v.isEmpty(), v.joinToString { it.detail })
    }

    @Test
    fun H10_does_not_count_the_cells_for_an_edge_between_cells_that_do_not_touch() {
        // Part 1 v1.12: such an edge runs along the grid lines, so the cells of its level are not obstacles for it.
        val v = violations("H10", layout(gap = 2.0))
        assertTrue(v.isEmpty(), v.joinToString { it.detail })
    }

    @Test
    fun H12_an_end_on_a_side_shared_with_a_touching_cell_is_exempt() {
        val v = violations("H12", layout(gap = 0.0, portSide = BorderSide.RIGHT))
        assertTrue(v.isEmpty(), v.joinToString { it.detail })
    }

    @Test
    fun H12_holds_on_a_side_not_shared() {
        val v = violations("H12", layout(gap = 0.0, portSide = BorderSide.TOP))
        assertEquals(listOf("e does not leave p at a right angle to its TOP side"), v.map { it.detail })
    }

    @Test
    fun H12_holds_where_the_cells_do_not_touch() {
        val v = violations("H12", layout(gap = 2.0, portSide = BorderSide.RIGHT))
        assertEquals(listOf("e does not leave p at a right angle to its RIGHT side"), v.map { it.detail })
    }

    /**
     * A has host port hp on its right side, shared with B, and port q on hp's [qSide]; the edge from q runs along the
     * shared border (up, or down for a TOP q), not out of q's side.
     */
    private fun portOnPort(qSide: BorderSide): HandLayout {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        h.node("A", 0.0, 0.0, 50.0, 50.0, ports = listOf(GraphLayoutCompoundPort("hp", ports = listOf(GraphLayoutCompoundPort("q")))))
        h.node("B", 50.0, 0.0, 50.0, 50.0)
        h.node("E", 200.0, 0.0, 20.0, 20.0)
        h.port("hp", "A", 47.0, 20.0, h = 12.0, side = BorderSide.RIGHT)
        if (BorderSide.RIGHT == qSide) h.port("q", "hp", 50.0, 23.0, side = qSide) else h.port("q", "hp", 47.0, 17.0, side = qSide)
        if (BorderSide.RIGHT == qSide) {
            h.edge("e", "q", "E", 50.0 to 26.0, 50.0 to -20.0, 210.0 to -20.0, 210.0 to 0.0)
        } else {
            h.edge("e", "q", "E", 50.0 to 17.0, 50.0 to 60.0, 210.0 to 60.0, 210.0 to 20.0)
        }
        return h
    }

    @Test
    fun H12_a_port_on_a_port_is_exempt_on_its_own_side_where_shared() {
        val v = violations("H12", portOnPort(BorderSide.RIGHT))
        assertTrue(v.isEmpty(), v.joinToString { it.detail })
    }

    @Test
    fun H12_a_port_on_a_port_whose_own_side_is_free_must_use_it() {
        val v = violations("H12", portOnPort(BorderSide.TOP))
        assertEquals(listOf("e does not leave q at a right angle to its TOP side"), v.map { it.detail })
    }

    /** A may only leave through its right side; B touches that side from y = [bTop] for 50; the edge leaves A upwards. */
    private fun restricted(bTop: Double): HandLayout {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        h.node("A", 0.0, 0.0, 50.0, 50.0, outgoingSides = setOf(FlowSide.RIGHT_OF_FLOW))
        h.node("B", 50.0, bTop, 50.0, 50.0)
        h.node("E", 200.0, -100.0, 20.0, 20.0)
        h.edge("e", "A", "E", 10.0 to 0.0, 10.0 to -90.0, 200.0 to -90.0)
        return h
    }

    @Test
    fun H12_a_restricted_end_is_exempt_when_every_allowed_side_is_wholly_shared() {
        val v = violations("H12", restricted(bTop = 0.0))
        assertTrue(v.isEmpty(), v.joinToString { it.detail })
    }

    @Test
    fun H12_a_restricted_end_must_use_the_free_stretch_of_an_allowed_side() {
        val v = violations("H12", restricted(bTop = -40.0))
        assertEquals(listOf("e does not leave A through a side in [RIGHT_OF_FLOW]"), v.map { it.detail })
    }

    /** A, B (a 2 dp gap) and E in a GRID level; B has port q on its top side; the edge from A to E runs at height [y] over q. */
    private fun pastCellPort(y: Double): HandLayout {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        h.node("A", 0.0, 0.0, 50.0, 50.0)
        h.node("B", 52.0, 0.0, 50.0, 50.0, ports = listOf(GraphLayoutCompoundPort("q")))
        h.node("E", 200.0, 0.0, 20.0, 20.0)
        h.port("q", "B", 74.0, -3.0, side = BorderSide.TOP)
        h.edge("e", "A", "E", 25.0 to 0.0, 25.0 to y, 210.0 to y, 210.0 to 0.0)
        return h
    }

    @Test
    fun H10_lets_a_route_along_the_grid_lines_pass_close_to_a_port_of_a_cell() {
        // Part 1 v1.13: 2 dp above q, closer than half the margin.
        val v = violations("H10", pastCellPort(y = -5.0))
        assertTrue(v.isEmpty(), v.joinToString { it.detail })
    }

    @Test
    fun H10_holds_a_route_along_the_grid_lines_out_of_a_port_of_a_cell() {
        val v = violations("H10", pastCellPort(y = -1.0))
        assertEquals(listOf("e runs through q"), v.map { it.detail })
    }
}
