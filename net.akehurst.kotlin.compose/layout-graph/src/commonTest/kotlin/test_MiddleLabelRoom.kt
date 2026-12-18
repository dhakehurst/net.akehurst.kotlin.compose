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
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** MIDDLE labels stay inside the container that holds their edge, and the layout keeps room for them. */
class test_MiddleLabelRoom {

    private val eps = 1e-6

    private fun box(centre: Offset, w: Float, h: Float) = Rect(centre.x - w / 2f, centre.y - h / 2f, centre.x + w / 2f, centre.y + h / 2f)

    @Test
    fun label_does_not_leave_the_child_area_of_its_container() {
        // A long vertical segment 18 dp from the child area's left side, then a horizontal one with room.
        val route = listOf(GraphPoint(22.0, 108.0), GraphPoint(22.0, 233.0), GraphPoint(119.25, 233.0), GraphPoint(119.25, 255.0))
        val area = Rect(4f, 30f, 300f, 300f)
        val label = EdgeLabelToPlace(route, EdgeContentPosition.MIDDLE, 42f, 16f, Offset(22f, 170.5f), area = area)
        val centre = placeEdgeLabels(listOf(label), emptyList(), 4f, 18f, true).single()
        val b = box(centre, 42f, 16f)
        assertTrue(b.left >= area.left - 0.5f && b.right <= area.right + 0.5f, "label $b leaves the child area $area")
    }

    @Test
    fun label_without_area_may_go_anywhere() {
        val route = listOf(GraphPoint(22.0, 108.0), GraphPoint(22.0, 233.0), GraphPoint(119.25, 233.0), GraphPoint(119.25, 255.0))
        val label = EdgeLabelToPlace(route, EdgeContentPosition.MIDDLE, 42f, 16f, Offset(22f, 170.5f))
        // It stays on the long vertical segment, though it sticks out left of x = 4.
        assertEquals(22f, placeEdgeLabels(listOf(label), emptyList(), 4f, 18f, true).single().x)
    }

    @Test
    fun beside_label_does_not_leave_the_child_area() {
        val route = listOf(GraphPoint(22.0, 100.0), GraphPoint(22.0, 250.0))
        val area = Rect(4f, 30f, 300f, 300f)
        val label = EdgeLabelToPlace(
            route, EdgeContentPosition.MIDDLE, 42f, 16f, Offset(0f, 175f), placement = EdgeLabelPlacement.BESIDE_LINE, clearance = 3f, area = area
        )
        val centre = placeEdgeLabels(listOf(label), emptyList(), 4f, 18f, true).single()
        val b = box(centre, 42f, 16f)
        assertTrue(b.left >= area.left - 0.5f, "label $b leaves the child area $area")
    }

    @Test
    fun fits_on_segment() {
        val size = GraphSize(42.0, 16.0)
        val area = OrthogonalEdgeRouter.Rect(4.0, 30.0, 300.0, 300.0)
        // Vertical line 18 dp from the area's side: the label (21 dp + gap each side) does not fit across.
        assertFalse(middleLabelFitsOnSegment(GraphPoint(22.0, 100.0), GraphPoint(22.0, 200.0), size, area, emptyList(), 2.0))
        assertTrue(middleLabelFitsOnSegment(GraphPoint(40.0, 100.0), GraphPoint(40.0, 200.0), size, area, emptyList(), 2.0))
        // A horizontal segment shorter than the label does not hold it.
        assertFalse(middleLabelFitsOnSegment(GraphPoint(40.0, 100.0), GraphPoint(70.0, 100.0), size, area, emptyList(), 2.0))
        // A node beside the line takes the middle of the segment; there is still room at its ends.
        val node = OrthogonalEdgeRouter.Rect(50.0, 120.0, 90.0, 180.0)
        assertTrue(middleLabelFitsOnSegment(GraphPoint(60.0, 100.0), GraphPoint(60.0, 200.0), size, area, listOf(node), 2.0))
        val bigNode = OrthogonalEdgeRouter.Rect(50.0, 110.0, 90.0, 190.0)
        assertFalse(middleLabelFitsOnSegment(GraphPoint(60.0, 100.0), GraphPoint(60.0, 200.0), size, area, listOf(bigNode), 2.0))
    }

    @Test
    fun growth_for_a_line_near_the_side() {
        val size = GraphSize(42.0, 16.0)
        val area = OrthogonalEdgeRouter.Rect(4.0, 30.0, 100.0, 300.0)
        val growth = middleLabelGrowth(listOf(GraphPoint(22.0, 100.0), GraphPoint(22.0, 200.0)), size, area, emptyList(), 2.0)
        assertNotNull(growth)
        // 23 dp needed left of the line, 18 there: 5 more each side.
        assertEquals(10.0, growth.width, eps)
        assertEquals(0.0, growth.height, eps)
        assertNull(middleLabelGrowth(listOf(GraphPoint(40.0, 100.0), GraphPoint(40.0, 200.0)), size, area, emptyList(), 2.0))
    }

    @Test
    fun slanted_segment_of_a_direct_edge() {
        val size = GraphSize(42.0, 16.0)
        val area = OrthogonalEdgeRouter.Rect(4.0, 30.0, 300.0, 300.0)
        // A diagonal well inside the area holds the label.
        assertTrue(middleLabelFitsOnSegment(GraphPoint(100.0, 100.0), GraphPoint(200.0, 200.0), size, area, emptyList(), 2.0))
        // A diagonal near the left side does not, and the container must grow for it.
        val near = listOf(GraphPoint(10.0, 60.0), GraphPoint(20.0, 260.0))
        assertFalse(middleLabelFits(near, size, area, emptyList(), 2.0))
        val growth = assertNotNull(middleLabelGrowth(near, size, area, emptyList(), 2.0))
        assertTrue(0.0 < growth.width, "no growth for $near: $growth")
        // A node over the whole diagonal leaves no place.
        val node = OrthogonalEdgeRouter.Rect(0.0, 0.0, 300.0, 300.0)
        assertFalse(middleLabelFitsOnSegment(GraphPoint(100.0, 100.0), GraphPoint(200.0, 200.0), size, null, listOf(node), 2.0))
    }

    /** Container c holding a narrow node a above node b, with an edge a -> b. */
    private fun state(): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph(id = "root")
        root.nodes["c"] = GraphLayoutCompoundNode(id = "c")
        root.children["c"] = GraphLayoutCompoundGraph(id = "c").also { g ->
            g.nodes["a"] = GraphLayoutCompoundNode(id = "a", widthHint = 20.0, heightHint = 20.0)
            g.nodes["b"] = GraphLayoutCompoundNode(id = "b", widthHint = 20.0, heightHint = 20.0)
            g.edges["e"] = GraphLayoutCompoundEdge(id = "e", sourceId = "a", targetId = "b")
        }
        return GraphLayoutCompoundGraphState(id = "test", root = root)
    }

    private fun blockers(result: CompoundLayoutResult) = result.nodeLayoutsById.values.filter { "c" != it.nodeId }
        .map { OrthogonalEdgeRouter.Rect(it.globalX, it.globalY, it.globalX + it.width, it.globalY + it.height) }

    @Test
    fun result_gives_the_area_of_the_container_holding_the_edge() {
        val metrics = ContainerChildHostMetrics(originX = 4.0, originY = 30.0, insetRight = 6.0, insetBottom = 8.0)
        val result = CompoundLayoutEngine().layout(state(), containerMetricsByNodeId = mapOf("c" to metrics))
        val c = result.nodeLayoutsById.getValue("c")
        val area = result.edgeAreaByEdgeId.getValue("e")
        assertEquals(c.globalX + 4.0, area.left, eps)
        assertEquals(c.globalY + 30.0, area.top, eps)
        assertEquals(c.globalX + c.width - 6.0, area.right, eps)
        assertEquals(c.globalY + c.height - 8.0, area.bottom, eps)
    }

    @Test
    fun container_grows_for_a_wide_middle_label() {
        val size = GraphSize(100.0, 16.0)
        val without = CompoundLayoutEngine().layout(state())
        val withoutArea = without.edgeAreaByEdgeId.getValue("e").let { OrthogonalEdgeRouter.Rect(it.left, it.top, it.right, it.bottom) }
        assertFalse(
            middleLabelFits(without.edgeRoutesByEdgeId.getValue("e"), size, withoutArea, blockers(without), MIDDLE_LABEL_ROOM_GAP),
            "test needs a container too narrow for the label"
        )
        val result = CompoundLayoutEngine().layout(state(), edgeMiddleLabelSizesById = mapOf("e" to size))
        val area = result.edgeAreaByEdgeId.getValue("e").let { OrthogonalEdgeRouter.Rect(it.left, it.top, it.right, it.bottom) }
        val route = result.edgeRoutesByEdgeId.getValue("e")
        assertTrue(middleLabelFits(route, size, area, blockers(result), MIDDLE_LABEL_ROOM_GAP), "no room for the label on $route in $area")
    }

    /** Node a above node b in the root graph, with a short edge a -> b. */
    private fun flat(): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph(id = "root")
        root.nodes["a"] = GraphLayoutCompoundNode(id = "a", widthHint = 40.0, heightHint = 20.0)
        root.nodes["b"] = GraphLayoutCompoundNode(id = "b", widthHint = 40.0, heightHint = 20.0)
        root.edges["e"] = GraphLayoutCompoundEdge(id = "e", sourceId = "a", targetId = "b")
        return GraphLayoutCompoundGraphState(id = "test", root = root)
    }

    @Test
    fun nodes_move_apart_for_a_tall_middle_label() {
        val size = GraphSize(30.0, 120.0)
        fun nodeRects(r: CompoundLayoutResult) = r.nodeLayoutsById.values
            .map { OrthogonalEdgeRouter.Rect(it.globalX, it.globalY, it.globalX + it.width, it.globalY + it.height) }
        val without = CompoundLayoutEngine().layout(flat())
        assertFalse(
            middleLabelFits(without.edgeRoutesByEdgeId.getValue("e"), size, null, nodeRects(without), MIDDLE_LABEL_ROOM_GAP),
            "test needs nodes too close for the label"
        )
        val result = CompoundLayoutEngine().layout(flat(), edgeMiddleLabelSizesById = mapOf("e" to size))
        val route = result.edgeRoutesByEdgeId.getValue("e")
        assertTrue(middleLabelFits(route, size, null, nodeRects(result), MIDDLE_LABEL_ROOM_GAP), "no room for the label on $route")
    }
}

/** The router moves a segment between two bends across, to where a MIDDLE label on it has room. */
class test_MiddleLabelRoomRouter {

    private val nodes = listOf(
        RouterNode("s", 0.0, 0.0, 40.0, 20.0, null),
        RouterNode("t", 300.0, 200.0, 40.0, 20.0, null),
        RouterNode("p", -100.0, 0.0, 95.0, 100.0, null),
        RouterNode("r", 60.0, -100.0, 340.0, 130.0, null),
        RouterNode("o", -50.0, 90.0, 330.0, 210.0, null),
        RouterNode("q", 345.0, 40.0, 55.0, 260.0, null)
    )
    private val tall = GraphSize(60.0, 50.0)

    @Test
    fun segment_moves_to_where_the_label_has_room() {
        val router = OrthogonalEdgeRouter()
        val blockers = nodes.map { OrthogonalEdgeRouter.Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        val plain = router.route(nodes, listOf(RouterEdge("e", "s", "t"))).getValue("e")
        assertFalse(middleLabelFits(plain, tall, null, blockers, MIDDLE_LABEL_ROOM_GAP), "test needs a route without room: $plain")
        val route = router.route(nodes, listOf(RouterEdge("e", "s", "t", middleLabelSize = tall))).getValue("e")
        assertTrue(middleLabelFits(route, tall, null, blockers, MIDDLE_LABEL_ROOM_GAP), "no room for the label on $route")
    }
}
