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
import net.akehurst.kotlin.compose.layout.graph.EdgeEndLabelSizes
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.GraphSize
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

/** The edges of the class diagram of vehicles (RECTILINEAR): no needless crossing, room for the end symbols. */
class test_DemoUmlClassVehicles {

    private val eps = 1e-6

    // The size the class boxes are measured at in the demo (at density 1).
    private val result = DemoScenarios.umlClassVehicles.let { scenario ->
        CompoundLayoutEngine().layout(scenario.toCompoundGraphState(), emptyMap(), scenario.nodes.associate { it.id to GraphSize(81.0, 50.0) })
    }

    private fun crosses(a: GraphPoint, b: GraphPoint, c: GraphPoint, d: GraphPoint): Boolean {
        val abHorizontal = abs(a.y - b.y) < eps
        val cdHorizontal = abs(c.y - d.y) < eps
        if (abHorizontal == cdHorizontal) return false
        val (h, v) = if (abHorizontal) (a to b) to (c to d) else (c to d) to (a to b)
        val (h1, h2) = h
        val (v1, v2) = v
        return v1.x > min(h1.x, h2.x) + eps && v1.x < max(h1.x, h2.x) - eps &&
            h1.y > min(v1.y, v2.y) + eps && h1.y < max(v1.y, v2.y) - eps
    }

    @Test
    fun generalisations_to_vehicle_do_not_cross() {
        val car = result.edgeRoutesByEdgeId.getValue("Car.g")
        val bicycle = result.edgeRoutesByEdgeId.getValue("Bicycle.g")
        val crossing = car.zipWithNext().any { (a, b) -> bicycle.zipWithNext().any { (c, d) -> crosses(a, b, c, d) } }
        assertTrue(!crossing, "Car.g $car crosses Bicycle.g $bicycle")
    }

    @Test
    fun car_end_of_car_engine_has_room_for_its_label() {
        val label = GraphSize(30.0, 14.0)
        val withLabels = DemoScenarios.umlClassVehicles.let { scenario ->
            CompoundLayoutEngine().layout(
                scenario.toCompoundGraphState(), emptyMap(), scenario.nodes.associate { it.id to GraphSize(81.0, 50.0) },
                edgeEndLabelSizesById = mapOf("CarEngine" to EdgeEndLabelSizes(start = label))
            )
        }
        val car = withLabels.nodeLayoutsById.getValue("Car")
        val start = withLabels.edgeRoutesByEdgeId.getValue("CarEngine").first()
        // The side of Car that CarEngine leaves: bottom or top (ends spread along x), or left or right (along y).
        val alongX = abs(start.y - (car.globalY + car.height)) < eps || abs(start.y - car.globalY) < eps
        val alongY = abs(start.x - car.globalX) < eps || abs(start.x - (car.globalX + car.width)) < eps
        assertTrue(alongX || alongY, "CarEngine does not leave Car's border: $start")
        // The ends on that side, in order along it.
        val ends = listOf("Car.g", "Car.ir", "CarEngine")
            .map { id -> id to withLabels.edgeRoutesByEdgeId.getValue(id).first() }
            .filter { (_, p) -> if (alongX) abs(p.y - start.y) < eps else abs(p.x - start.x) < eps }
            .sortedBy { (_, p) -> if (alongX) p.x else p.y }
        val i = ends.indexOfFirst { (id, _) -> "CarEngine" == id }
        // Its label goes beside its line (right of a vertical line, above a horizontal one), unless it is the first or
        // last end there (then it goes outside, needing no room).
        if (i in 1 until ends.lastIndex) {
            val room = if (alongX) ends[i + 1].second.x - ends[i].second.x else ends[i].second.y - ends[i - 1].second.y
            val needed = 3.0 + (if (alongX) label.width else label.height) + 12.0
            assertTrue(room >= needed - eps, "only $room dp beside CarEngine for its label: $ends")
        }
    }

    @Test
    fun last_segment_of_a_generalisation_holds_its_triangle() {
        listOf("Car.g", "Bicycle.g", "Car.ir").forEach { id ->
            val route = result.edgeRoutesByEdgeId.getValue(id)
            val (a, b) = route.takeLast(2)
            // Triangle 14 dp long plus its 1.5 dp stroke, plus the 4 dp gap.
            assertTrue(hypot(b.x - a.x, b.y - a.y) >= 19.5 - eps, "$id last segment too short: $route")
        }
    }
}
