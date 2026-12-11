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
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class test_BusKeepsClear {

    private val edgeSpacing = OrthogonalEdgeRouter().edgeSpacing

    private fun node(id: String) = GraphLayoutCompoundNode(id = id, widthHint = 100.0, heightHint = 50.0)

    private val triangle = GraphLayoutEdgeSymbol(pathPoints = listOf(Offset(0f, 0f), Offset(-12f, -6f), Offset(-12f, 6f)))

    /**
     * Car and Bicycle generalise Vehicle (one bus group), and Buyer, in the same layer, has an association to it (another
     * group). The layered layout puts Buyer straight above Vehicle, where the generalisations' trunk meets it.
     */
    private fun state(): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.BUS))
        listOf("Bicycle", "Buyer", "Car", "Vehicle").forEach { root.nodes[it] = node(it) }
        root.edges["Car.g"] = GraphLayoutCompoundEdge("Car.g", "Car", "Vehicle", busGroup = "generalization")
        root.edges["Bicycle.g"] = GraphLayoutCompoundEdge("Bicycle.g", "Bicycle", "Vehicle", busGroup = "generalization")
        root.edges["Owns"] = GraphLayoutCompoundEdge("Owns", "Buyer", "Vehicle", busGroup = "association")
        val s = GraphLayoutCompoundGraphState(id = "s", routing = EdgeRouting.BUS, root = root)
        s.addEdgeContent("Car.g", GraphLayoutEdgeContent(endSymbol = triangle))
        s.addEdgeContent("Bicycle.g", GraphLayoutEdgeContent(endSymbol = triangle))
        return s
    }

    @Test
    fun an_edge_off_the_bus_keeps_clear_of_the_trunk() {
        val r = CompoundLayoutEngine().layout(state())
        val bus = r.edgeBuses.single()
        assertEquals(listOf("Bicycle.g", "Car.g"), bus.edgeIds)
        val vehicle = r.nodeLayoutsById.getValue("Vehicle")
        val buyer = r.nodeLayoutsById.getValue("Buyer")
        assertTrue(1e-6 > abs((buyer.globalX + buyer.width / 2) - (vehicle.globalX + vehicle.width / 2)), "Buyer is straight above Vehicle")
        val owns = assertNotNull(r.edgeRoutesByEdgeId["Owns"])
        bus.edgeIds.forEach { id ->
            val busRoute = r.edgeRoutesByEdgeId.getValue(id)
            assertFalse(shareSegment(owns, busRoute), "Owns shares a segment with $id: $owns $busRoute")
        }
        val trunkEnd = r.edgeRoutesByEdgeId.getValue("Car.g").last()
        val ownsEnd = owns.last()
        val distance = abs(ownsEnd.x - trunkEnd.x) + abs(ownsEnd.y - trunkEnd.y)
        assertTrue(distance >= edgeSpacing - 1e-6, "Owns ends $distance from the trunk: $ownsEnd, $trunkEnd")
    }
}
