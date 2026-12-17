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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * H14 spacing on hand-made layouts: a self loop of node A and a loop from A's port p back into A, one nested inside
 * the other on A's top side. The router's edge spacing is 8.
 */
class test_LoopSpacing {

    private fun layout(selfLoopMiddleY: Double): HandLayout {
        val h = HandLayout()
        h.node("A", 0.0, 0.0, 100.0, 100.0, ports = listOf(GraphLayoutCompoundPort("p")))
        h.port("p", "A", 45.0, -3.0, side = BorderSide.TOP)
        h.edge("e1", "A", "A", 30.0 to 0.0, 30.0 to selfLoopMiddleY, 70.0 to selfLoopMiddleY, 70.0 to 0.0)
        h.edge("e2", "p", "A", 48.0 to -3.0, 48.0 to -14.0, 60.0 to -14.0, 60.0 to 0.0)
        return h
    }

    @Test
    fun port_loop_too_close_to_self_loop() {
        val violations = HardConstraints.all.getValue("H14")(layout(-20.0).analysis())
        assertEquals(1, violations.size, violations.joinToString { it.detail })
        assertTrue(violations.single().detail.startsWith("loops e1 and e2 are 6"), violations.single().detail)
    }

    @Test
    fun port_loop_spaced_from_self_loop() {
        val violations = HardConstraints.all.getValue("H14")(layout(-24.0).analysis())
        assertTrue(violations.isEmpty(), violations.joinToString { it.detail })
    }
}
