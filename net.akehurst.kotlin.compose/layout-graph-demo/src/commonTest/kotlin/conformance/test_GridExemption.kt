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
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The GRID exemptions of H10 and H12 (formal spec part 1 v1.11) on hand-made layouts: cells A and B of a GRID level,
 * 50 x 50 each, touch along x = 50 unless [gap] parts them; E is a cell far to the right. The router margin is 12.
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
                h.edge("e", "p", "E", 53.0 to 25.0, 53.0 to -20.0, 210.0 to -20.0, 210.0 to 0.0)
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
    fun H10_holds_beside_a_cell_that_does_not_touch() {
        val v = violations("H10", layout(gap = 2.0))
        assertEquals(listOf("e is 2.0 from B"), v.map { it.detail })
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
}
