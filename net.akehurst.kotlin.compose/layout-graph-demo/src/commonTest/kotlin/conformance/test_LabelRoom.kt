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

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.CompoundNodeLayout
import net.akehurst.kotlin.compose.layout.graph.CompoundRect
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.PlacedEdgeLabel
import kotlin.test.Test
import kotlin.test.assertEquals

/** A7 (formal spec part 3, section 4.1 item 18) on small hand-made layouts. */
class test_LabelRoom {

    private fun node(id: String, x: Double, y: Double) = CompoundNodeLayout(id, "root", x, y, x, y, NODE, NODE, isContainer = false)

    // Nodes A (0..40) and B (200..240) on one row, edge e1 from A to B along y = 20, edge e2 below along y = 100.
    private val layout = CompoundLayoutResult(
        nodeLayoutsById = mapOf("A" to node("A", 0.0, 0.0), "B" to node("B", 200.0, 0.0)),
        graphLayoutsById = emptyMap(),
        edgeRoutesByEdgeId = mapOf(
            "e1" to listOf(GraphPoint(40.0, 20.0), GraphPoint(200.0, 20.0)),
            "e2" to listOf(GraphPoint(40.0, 100.0), GraphPoint(200.0, 100.0))
        )
    )

    private fun label(edgeId: String, left: Double, top: Double, position: EdgeContentPosition = EdgeContentPosition.MIDDLE) =
        PlacedEdgeLabel(edgeId, position, CompoundRect(left, top, left + LABEL_W, top + LABEL_H))

    @Test
    fun a_label_on_its_own_line_in_free_space_has_room() {
        assertEquals(0, a7LabelOverlaps(layout, listOf(label("e1", 100.0, 14.0))))
    }

    @Test
    fun a_label_over_a_node_has_no_room() {
        assertEquals(1, a7LabelOverlaps(layout, listOf(label("e1", 30.0, 14.0))))
    }

    @Test
    fun a_label_over_another_edge_has_no_room() {
        assertEquals(1, a7LabelOverlaps(layout, listOf(label("e1", 100.0, 94.0))))
    }

    @Test
    fun two_overlapping_labels_both_count() {
        assertEquals(2, a7LabelOverlaps(layout, listOf(label("e1", 100.0, 30.0), label("e2", 110.0, 34.0))))
    }

    @Test
    fun touching_within_the_tolerance_is_room() {
        // Half the tolerance into node B, and labels sharing a side.
        val l1 = label("e1", 200.0 - LABEL_W + LABEL_TOLERANCE / 2.0, 25.0)
        val l2 = label("e2", 200.0 - 2 * LABEL_W + LABEL_TOLERANCE / 2.0, 25.0)
        assertEquals(0, a7LabelOverlaps(layout, listOf(l1, l2)))
    }

    private companion object {
        const val NODE = 40.0
        const val LABEL_W = 30.0
        const val LABEL_H = 12.0
    }
}
