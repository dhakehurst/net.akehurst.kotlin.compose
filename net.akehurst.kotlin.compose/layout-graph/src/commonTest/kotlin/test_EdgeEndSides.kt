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

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class test_EdgeEndSides {

    private val eps = 1e-6

    private fun node(id: String, w: Double = 100.0, h: Double = 50.0, incoming: Set<FlowSide>? = null, outgoing: Set<FlowSide>? = null) =
        GraphLayoutCompoundNode(id = id, widthHint = w, heightHint = h, incomingSides = incoming, outgoingSides = outgoing)

    private fun edge(id: String, s: String, t: String) = GraphLayoutCompoundEdge(id, s, t)

    private fun layout(root: GraphLayoutCompoundGraph, routing: EdgeRouting) =
        CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root))

    /**
     * A fork bar: A -> Fork -> B, C, D, plus a back edge D -> Fork that must still enter from upstream.
     * The bar is wide and thin across the flow.
     */
    private fun forkGraph(direction: LayerDirection, routing: EdgeRouting): GraphLayoutCompoundGraph {
        val across = LayerDirection.TOP_DOWN == direction
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = routing, direction = direction))
        root.nodes["A"] = node("A")
        root.nodes["Fork"] = node(
            "Fork", w = if (across) 300.0 else 8.0, h = if (across) 8.0 else 300.0,
            incoming = setOf(FlowSide.UPSTREAM), outgoing = setOf(FlowSide.DOWNSTREAM)
        )
        root.nodes["B"] = node("B")
        root.nodes["C"] = node("C")
        root.nodes["D"] = node("D")
        root.edges["e0"] = edge("e0", "A", "Fork")
        root.edges["e1"] = edge("e1", "Fork", "B")
        root.edges["e2"] = edge("e2", "Fork", "C")
        root.edges["e3"] = edge("e3", "Fork", "D")
        root.edges["e4"] = edge("e4", "D", "Fork")
        return root
    }

    private fun onSide(n: CompoundNodeLayout, side: BorderSide, p: GraphPoint): Boolean = when (side) {
        BorderSide.TOP -> abs(p.y - n.globalY) < eps && p.x > n.globalX - eps && p.x < n.globalX + n.width + eps
        BorderSide.BOTTOM -> abs(p.y - (n.globalY + n.height)) < eps && p.x > n.globalX - eps && p.x < n.globalX + n.width + eps
        BorderSide.LEFT -> abs(p.x - n.globalX) < eps && p.y > n.globalY - eps && p.y < n.globalY + n.height + eps
        BorderSide.RIGHT -> abs(p.x - (n.globalX + n.width)) < eps && p.y > n.globalY - eps && p.y < n.globalY + n.height + eps
    }

    private fun checkFork(direction: LayerDirection, routing: EdgeRouting) {
        val r = layout(forkGraph(direction, routing), routing)
        val fork = assertNotNull(r.nodeLayoutsById["Fork"])
        val upstream = FlowSide.UPSTREAM.toBorderSide(direction)
        val downstream = FlowSide.DOWNSTREAM.toBorderSide(direction)
        listOf("e0", "e4").forEach { id ->
            val route = assertNotNull(r.edgeRoutesByEdgeId[id])
            assertTrue(onSide(fork, upstream, route.last()), "$id ends on the upstream side: $route")
            assertEquals(upstream, r.edgeEndAnchorsByEdgeId[id]?.target?.side)
        }
        val outEnds = listOf("e1", "e2", "e3").map { id ->
            val route = assertNotNull(r.edgeRoutesByEdgeId[id])
            assertTrue(onSide(fork, downstream, route.first()), "$id starts on the downstream side: $route")
            assertEquals(downstream, r.edgeEndAnchorsByEdgeId[id]?.source?.side)
            route.first()
        }
        // Spread, not merged.
        assertEquals(3, outEnds.distinct().size, "outgoing ends are spread: $outEnds")
        // Edges not at the fork have no anchors.
        assertNull(r.edgeEndAnchorsByEdgeId["none"])
    }

    @Test
    fun rectilinear_fork_top_down() = checkFork(LayerDirection.TOP_DOWN, EdgeRouting.RECTILINEAR)

    @Test
    fun rectilinear_fork_left_right() = checkFork(LayerDirection.LEFT_RIGHT, EdgeRouting.RECTILINEAR)

    @Test
    fun direct_fork_top_down() = checkFork(LayerDirection.TOP_DOWN, EdgeRouting.DIRECT)

    @Test
    fun direct_fork_left_right() = checkFork(LayerDirection.LEFT_RIGHT, EdgeRouting.DIRECT)

    @Test
    fun rectilinear_route_leaves_at_a_right_angle() {
        val r = layout(forkGraph(LayerDirection.TOP_DOWN, EdgeRouting.RECTILINEAR), EdgeRouting.RECTILINEAR)
        listOf("e1", "e2", "e3").forEach { id ->
            val route = r.edgeRoutesByEdgeId.getValue(id)
            assertEquals(route[0].x, route[1].x, eps, "$id leaves the bottom straight down: $route")
            assertTrue(route[1].y > route[0].y, "$id goes down first: $route")
        }
        val back = r.edgeRoutesByEdgeId.getValue("e4")
        assertEquals(back.last().x, back[back.size - 2].x, eps, "back edge comes into the top straight down: $back")
        assertTrue(back[back.size - 2].y < back.last().y, "from above: $back")
    }

    private fun checkDirectBackEdge(direction: LayerDirection) {
        val r = layout(forkGraph(direction, EdgeRouting.DIRECT), EdgeRouting.DIRECT)
        val fork = r.nodeLayoutsById.getValue("Fork")
        val upstream = FlowSide.UPSTREAM.toBorderSide(direction)
        // D is downstream of the fork, so the back edge comes in through a stub in front of the upstream side.
        val back = r.edgeRoutesByEdgeId.getValue("e4")
        assertTrue(3 <= back.size, "has a stub: $back")
        assertTrue(0.0 < beyondSide(fork, upstream, back[back.size - 2]), "stub is in front of the upstream side: $back")
        back.zipWithNext().forEach { (p, q) ->
            val crosses = segmentCrossesRect(p, q, fork.globalX, fork.globalY, fork.globalX + fork.width, fork.globalY + fork.height)
            assertTrue(!crosses, "segment $p -> $q of the back edge crosses the fork: $back")
        }
        // A forward edge stays a single straight line.
        assertEquals(2, r.edgeRoutesByEdgeId.getValue("e1").size)
    }

    @Test
    fun direct_back_edge_goes_round_the_bar_top_down() = checkDirectBackEdge(LayerDirection.TOP_DOWN)

    @Test
    fun direct_back_edge_goes_round_the_bar_left_right() = checkDirectBackEdge(LayerDirection.LEFT_RIGHT)

    @Test
    fun allowed_side_facing_the_other_end_is_chosen() {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.RECTILINEAR))
        root.nodes["A"] = node("A", incoming = setOf(FlowSide.LEFT_OF_FLOW, FlowSide.RIGHT_OF_FLOW, FlowSide.DOWNSTREAM))
        root.nodes["B"] = node("B")
        root.edges["e"] = edge("e", "B", "A")
        val r = layout(root, EdgeRouting.RECTILINEAR)
        val a = r.nodeLayoutsById.getValue("A")
        val b = r.nodeLayoutsById.getValue("B")
        val side = assertNotNull(r.edgeEndAnchorsByEdgeId["e"]?.target?.side)
        // B is above A (UPSTREAM is not allowed), so the end goes on the side nearest to facing B.
        assertTrue(b.globalY < a.globalY)
        assertTrue(side in setOf(BorderSide.LEFT, BorderSide.RIGHT, BorderSide.BOTTOM))
        assertTrue(onSide(a, side, r.edgeRoutesByEdgeId.getValue("e").last()))
    }

    @Test
    fun flow_sides_map_to_border_sides() {
        assertEquals(BorderSide.TOP, FlowSide.UPSTREAM.toBorderSide(LayerDirection.TOP_DOWN))
        assertEquals(BorderSide.BOTTOM, FlowSide.DOWNSTREAM.toBorderSide(LayerDirection.TOP_DOWN))
        assertEquals(BorderSide.LEFT, FlowSide.LEFT_OF_FLOW.toBorderSide(LayerDirection.TOP_DOWN))
        assertEquals(BorderSide.RIGHT, FlowSide.RIGHT_OF_FLOW.toBorderSide(LayerDirection.TOP_DOWN))
        assertEquals(BorderSide.LEFT, FlowSide.UPSTREAM.toBorderSide(LayerDirection.LEFT_RIGHT))
        assertEquals(BorderSide.RIGHT, FlowSide.DOWNSTREAM.toBorderSide(LayerDirection.LEFT_RIGHT))
        assertEquals(BorderSide.TOP, FlowSide.LEFT_OF_FLOW.toBorderSide(LayerDirection.LEFT_RIGHT))
        assertEquals(BorderSide.BOTTOM, FlowSide.RIGHT_OF_FLOW.toBorderSide(LayerDirection.LEFT_RIGHT))
    }

    @Test
    fun layouts_without_a_direction_count_as_top_down() {
        assertEquals(LayerDirection.TOP_DOWN, TessellateChildLayout.layerDirection)
        assertEquals(LayerDirection.TOP_DOWN, TreeChildLayout().layerDirection)
        assertEquals(LayerDirection.LEFT_RIGHT, SugiyamaChildLayout(direction = LayerDirection.LEFT_RIGHT).layerDirection)
    }

    @Test
    fun bus_at_a_restricted_node_uses_an_allowed_side_only() {
        // Fork with three targets below it: they may share a bus on the downstream side only.
        val r = layout(forkGraph(LayerDirection.TOP_DOWN, EdgeRouting.BUS), EdgeRouting.BUS)
        val fork = r.nodeLayoutsById.getValue("Fork")
        r.edgeBuses.filter { "Fork" == it.nodeId }.forEach { bus ->
            val allowed = if (bus.edgeIds.all { "Fork" == r.edgeEndpointsByEdgeId.getValue(it).first }) BorderSide.BOTTOM else BorderSide.TOP
            assertEquals(allowed, bus.side, "bus $bus")
        }
        listOf("e0", "e4").forEach { id ->
            assertTrue(onSide(fork, BorderSide.TOP, r.edgeRoutesByEdgeId.getValue(id).last()), "$id ends on the top")
        }
        listOf("e1", "e2", "e3").forEach { id ->
            assertTrue(onSide(fork, BorderSide.BOTTOM, r.edgeRoutesByEdgeId.getValue(id).first()), "$id starts on the bottom")
        }
    }

    @Test
    fun edges_not_at_a_restricted_node_are_unchanged() {
        // The fork graph plus edges that do not touch the fork, with and without the fork's side limits.
        fun graph(routing: EdgeRouting, restricted: Boolean): GraphLayoutCompoundGraph {
            val root = forkGraph(LayerDirection.TOP_DOWN, routing)
            if (!restricted) root.nodes["Fork"] = root.nodes.getValue("Fork").copy(incomingSides = null, outgoingSides = null)
            root.nodes["P"] = node("P")
            root.nodes["Q"] = node("Q")
            root.edges["u1"] = edge("u1", "P", "Q")
            root.edges["u2"] = edge("u2", "Q", "B")
            root.edges["u3"] = edge("u3", "A", "P")
            root.edges["u4"] = edge("u4", "C", "D")
            return root
        }
        // RECTILINEAR is left out: the router spaces parallel segments of all edges together, so an unrelated edge
        // keeps its path but can move by a lane next to an edge whose end moved.
        listOf(EdgeRouting.DIRECT, EdgeRouting.BUS).forEach { routing ->
            val plain = layout(graph(routing, false), routing)
            val restricted = layout(graph(routing, true), routing)
            listOf("u1", "u2", "u3", "u4").forEach { id ->
                assertEquals(plain.edgeRoutesByEdgeId[id], restricted.edgeRoutesByEdgeId[id], "$routing $id")
            }
            assertTrue(restricted.edgeEndAnchorsByEdgeId.keys.none { it.startsWith("u") }, "$routing")
        }
    }

    @Test
    fun hints_follow_flow_are_swapped_left_right() {
        fun size(direction: LayerDirection, follow: Boolean): Pair<Double, Double> {
            val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(direction = direction))
            root.nodes["Bar"] = GraphLayoutCompoundNode("Bar", widthHint = 160.0, heightHint = 6.0, hintsFollowFlow = follow)
            val n = layout(root, EdgeRouting.DIRECT).nodeLayoutsById.getValue("Bar")
            return n.width to n.height
        }
        assertEquals(160.0 to 6.0, size(LayerDirection.TOP_DOWN, true))
        assertEquals(6.0 to 160.0, size(LayerDirection.LEFT_RIGHT, true))
        assertEquals(160.0 to 6.0, size(LayerDirection.LEFT_RIGHT, false))
    }

    @Test
    fun slot_snaps_to_the_other_end_when_close() {
        // Slots 25, 50, 75 on a side from 0 to 100; the other ends are at 27, 60 and 90.
        val snapped = snapToOtherEnds(
            listOf(25.0, 50.0, 75.0), listOf(27.0, 60.0, 90.0), emptyList(), reach = 12.5, minGap = 8.0, sideStart = 0.0, sideEnd = 100.0
        )
        // 27 is within reach; 60 is within reach; 90 is too far from 75.
        assertEquals(listOf(27.0, 60.0, 75.0), snapped)
    }

    @Test
    fun slot_does_not_snap_too_close_to_a_neighbour_a_fixed_line_or_a_corner() {
        assertEquals(listOf(25.0, 50.0), snapToOtherEnds(listOf(25.0, 50.0), listOf(45.0, 50.0), emptyList(), 25.0, 8.0, 0.0, 75.0), "neighbour")
        assertEquals(listOf(25.0), snapToOtherEnds(listOf(25.0), listOf(30.0), listOf(33.0), 25.0, 8.0, 0.0, 50.0), "fixed line")
        assertEquals(listOf(10.0), snapToOtherEnds(listOf(10.0), listOf(3.0), emptyList(), 25.0, 8.0, 0.0, 50.0), "corner")
    }

    @Test
    fun rectilinear_edges_into_a_join_have_no_jog_when_nearly_opposite_their_slot() {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.RECTILINEAR))
        root.nodes["S"] = node("S")
        root.nodes["X"] = node("X", w = 70.0)
        root.nodes["Y"] = node("Y", w = 60.0)
        root.nodes["Z"] = node("Z", w = 55.0)
        root.nodes["Join"] = node("Join", w = 160.0, h = 6.0, incoming = setOf(FlowSide.UPSTREAM), outgoing = setOf(FlowSide.DOWNSTREAM))
        listOf("X", "Y", "Z").forEach {
            root.edges["s$it"] = edge("s$it", "S", it)
            root.edges["j$it"] = edge("j$it", it, "Join")
        }
        val r = layout(root, EdgeRouting.RECTILINEAR)
        val join = r.nodeLayoutsById.getValue("Join")
        val spacing = join.width / 4.0
        var snapped = 0
        listOf("X", "Y", "Z").sortedBy { r.nodeLayoutsById.getValue(it).globalX }.forEachIndexed { i, id ->
            val n = r.nodeLayoutsById.getValue(id)
            val centre = n.globalX + n.width / 2.0
            val evenSlot = join.globalX + spacing * (i + 1)
            val route = r.edgeRoutesByEdgeId.getValue("j$id")
            if (abs(centre - evenSlot) <= spacing / 2.0) {
                snapped++
                assertEquals(centre, route.last().x, eps, "$id end is on its centre line: $route")
                assertEquals(2, route.size, "$id runs straight: $route")
            }
        }
        assertTrue(0 < snapped, "at least one end is near its centre line")
    }
}
