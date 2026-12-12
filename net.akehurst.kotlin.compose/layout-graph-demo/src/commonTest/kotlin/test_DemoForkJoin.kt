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

package net.akehurst.kotlin.compose.layout.graph.demo

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.GraphSize
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotEquals

/** The fork and join activity, left to right (RECTILINEAR): the edges into and out of an action part at the action. */
class test_DemoForkJoin {

    private val eps = 1e-6

    // The sizes the demo measures (at density 1).
    private val sizes = mapOf(
        "Start" to GraphSize(22.0, 22.0), "Receive" to GraphSize(111.0, 36.0), "Fork" to GraphSize(6.0, 160.0),
        "Pack" to GraphSize(56.0, 36.0), "Invoice" to GraphSize(71.0, 36.0), "Notify" to GraphSize(64.0, 36.0),
        "Join" to GraphSize(6.0, 160.0), "Check" to GraphSize(36.0, 36.0), "Ship" to GraphSize(54.0, 36.0),
        "Hold" to GraphSize(56.0, 36.0), "Cancel" to GraphSize(69.0, 36.0), "End" to GraphSize(26.0, 26.0)
    )

    private val result = DemoScenarios.forkAndJoinLeftRight.let { scenario ->
        CompoundLayoutEngine().layout(scenario.toCompoundGraphState(), emptyMap(), sizes)
    }

    /** The side of [nodeId] that [end] lies on: "left", "right", "top" or "bottom". */
    private fun sideOf(nodeId: String, end: GraphPoint): String {
        val n = result.nodeLayoutsById.getValue(nodeId)
        return when {
            abs(end.x - n.globalX) < eps -> "left"
            abs(end.x - (n.globalX + n.width)) < eps -> "right"
            abs(end.y - n.globalY) < eps -> "top"
            else -> "bottom"
        }
    }

    /**
     * The edge into [action] (from the fork bar) and the edge out of it (to the join bar) turn opposite ways: they
     * must not meet the same side of it side by side.
     */
    private fun checkAction(action: String, into: String, outOf: String) {
        val a = result.edgeRoutesByEdgeId.getValue(into)
        val b = result.edgeRoutesByEdgeId.getValue(outOf)
        assertNotEquals(sideOf(action, a.last()), sideOf(action, b.first()), "$into and $outOf meet the same side of $action:\n$a\n$b")
    }

    @Test
    fun edges_into_and_out_of_pack_part_at_pack() = checkAction("Pack", "e_fj_3", "e_fj_6")

    @Test
    fun edges_into_and_out_of_invoice_part_at_invoice() = checkAction("Invoice", "e_fj_4", "e_fj_7")
}
