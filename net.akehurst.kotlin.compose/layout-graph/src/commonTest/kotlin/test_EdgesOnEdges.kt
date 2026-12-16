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
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class test_EdgesOnEdges {

    private fun node(id: String) = GraphLayoutCompoundNode(id = id, widthHint = 100.0, heightHint = 50.0)

    private fun edge(id: String, s: String, t: String, sourceAlong: Double = 0.5, targetAlong: Double = 0.5) =
        GraphLayoutCompoundEdge(id, s, t, sourceAlong = sourceAlong, targetAlong = targetAlong)

    private fun state(root: GraphLayoutCompoundGraph, routing: EdgeRouting) = GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root)

    private fun layout(root: GraphLayoutCompoundGraph, routing: EdgeRouting) = CompoundLayoutEngine().layout(state(root, routing))

    /** A, B, C; e1 A -> B; e2 C -> e1. */
    private fun abc(routing: EdgeRouting, direction: LayerDirection = LayerDirection.TOP_DOWN): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = routing, direction = direction))
        listOf("A", "B", "C").forEach { root.nodes[it] = node(it) }
        root.edges["e1"] = edge("e1", "A", "B")
        root.edges["e2"] = edge("e2", "C", "e1")
        return root
    }

    private fun length(route: List<GraphPoint>) = route.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }.sum()

    /** The point at [along] of the length of [route]. */
    private fun at(route: List<GraphPoint>, along: Double): GraphPoint {
        var remaining = along * length(route)
        route.zipWithNext().forEach { (a, b) ->
            val l = hypot(b.x - a.x, b.y - a.y)
            if (remaining <= l) return GraphPoint(a.x + (b.x - a.x) * remaining / l, a.y + (b.y - a.y) * remaining / l)
            remaining -= l
        }
        return route.last()
    }

    private fun distance(a: GraphPoint, b: GraphPoint) = hypot(a.x - b.x, a.y - b.y)

    /** Distance from [p] to the nearest point of the rectangle of [n] (0 inside). */
    private fun distance(n: CompoundNodeLayout, p: GraphPoint): Double {
        val dx = maxOf(n.globalX - p.x, 0.0, p.x - (n.globalX + n.width))
        val dy = maxOf(n.globalY - p.y, 0.0, p.y - (n.globalY + n.height))
        return hypot(dx, dy)
    }

    private fun onBorder(n: CompoundNodeLayout, p: GraphPoint): Boolean {
        val eps = 1e-6
        val inX = p.x > n.globalX - eps && p.x < n.globalX + n.width + eps
        val inY = p.y > n.globalY - eps && p.y < n.globalY + n.height + eps
        val onX = abs(p.x - n.globalX) < eps || abs(p.x - (n.globalX + n.width)) < eps
        val onY = abs(p.y - n.globalY) < eps || abs(p.y - (n.globalY + n.height)) < eps
        return inX && inY && (onX || onY)
    }

    private fun checkAbc(routing: EdgeRouting, direction: LayerDirection = LayerDirection.TOP_DOWN) {
        val r = layout(abc(routing, direction), routing)
        val e1 = assertNotNull(r.edgeRoutesByEdgeId["e1"])
        val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"], "e2 is routed")
        val mid = at(e1, 0.5)
        assertTrue(1.0 > distance(e2.last(), mid), "e2 ends at e1's midpoint $mid: $e2 (e1 $e1)")
        val c = assertNotNull(r.nodeLayoutsById["C"])
        assertTrue(onBorder(c, e2.first()), "e2 starts on C's border: $e2")
        // C is beside e1: closer to its midpoint than the node spacing (100).
        assertTrue(50.0 > distance(c, mid), "C is beside e1's midpoint $mid: $c")
        val ends = assertNotNull(r.edgeEndsOnEdgesByEdgeId["e2"])
        assertNull(ends.source)
        assertEquals("e1", ends.target?.edgeId)
        assertTrue(1.0 > distance(ends.target!!.point, mid))
        assertEquals("C" to "e1", r.edgeEndpointsByEdgeId["e2"])
    }

    @Test
    fun direct_note_on_edge_ends_at_its_midpoint() = checkAbc(EdgeRouting.DIRECT)

    @Test
    fun rectilinear_note_on_edge_ends_at_its_midpoint() = checkAbc(EdgeRouting.RECTILINEAR)

    @Test
    fun bus_note_on_edge_ends_at_its_midpoint() = checkAbc(EdgeRouting.BUS)

    @Test
    fun left_right_note_on_edge_ends_at_its_midpoint() {
        checkAbc(EdgeRouting.DIRECT, LayerDirection.LEFT_RIGHT)
        checkAbc(EdgeRouting.RECTILINEAR, LayerDirection.LEFT_RIGHT)
    }

    @Test
    fun rectilinear_route_leaves_the_edge_at_a_right_angle() {
        val r = layout(abc(EdgeRouting.RECTILINEAR), EdgeRouting.RECTILINEAR)
        val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
        e2.zipWithNext().forEach { (a, b) -> assertTrue(1e-6 > abs(a.x - b.x) || 1e-6 > abs(a.y - b.y), "orthogonal: $e2") }
        val e1 = assertNotNull(r.edgeRoutesByEdgeId["e1"])
        // e1 runs vertically from A down to B, so e2 arrives horizontally.
        val (p, q) = e2[e2.lastIndex - 1] to e2.last()
        assertTrue(e1.zipWithNext().all { (a, b) -> 1e-6 > abs(a.x - b.x) }, "e1 is vertical: $e1")
        assertTrue(1e-6 > abs(p.y - q.y), "last segment is horizontal: $e2")
    }

    @Test
    fun an_edge_on_an_edge_leaves_a_node_through_a_side_it_allows() {
        // C limits the side its outgoing edges leave by: the edge to e1 keeps to it on every side.
        FlowSide.entries.forEach { flowSide ->
            val root = abc(EdgeRouting.RECTILINEAR)
            root.nodes["C"] = GraphLayoutCompoundNode(id = "C", widthHint = 100.0, heightHint = 50.0, outgoingSides = setOf(flowSide))
            val r = layout(root, EdgeRouting.RECTILINEAR)
            val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
            val c = r.nodeLayoutsById.getValue("C")
            val (p, q) = e2[0] to e2[1]
            val ok = when (flowSide.toBorderSide(LayerDirection.TOP_DOWN)) {
                BorderSide.TOP -> 1e-6 > abs(p.y - c.globalY) && 1e-6 > abs(p.x - q.x) && q.y < p.y
                BorderSide.BOTTOM -> 1e-6 > abs(p.y - c.globalY - c.height) && 1e-6 > abs(p.x - q.x) && q.y > p.y
                BorderSide.LEFT -> 1e-6 > abs(p.x - c.globalX) && 1e-6 > abs(p.y - q.y) && q.x < p.x
                BorderSide.RIGHT -> 1e-6 > abs(p.x - c.globalX - c.width) && 1e-6 > abs(p.y - q.y) && q.x > p.x
            }
            assertTrue(ok, "$flowSide: e2 $e2 leaves C ${c.globalX},${c.globalY},${c.width},${c.height}")
        }
    }

    @Test
    fun an_edge_from_a_container_to_an_edge_inside_it_stays_inside_even_when_the_container_limits_its_sides() {
        // K only lets edges leave downstream, but the edge to e1 (inside K) is not limited by that: it starts on K's
        // border and goes inwards, not out of K and back in.
        listOf(FlowSide.DOWNSTREAM, FlowSide.RIGHT_OF_FLOW).forEach { flowSide ->
            val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.RECTILINEAR))
            root.nodes["K"] = GraphLayoutCompoundNode(id = "K", outgoingSides = setOf(flowSide))
            val inner = GraphLayoutCompoundGraph("K")
            inner.nodes["A"] = GraphLayoutCompoundNode(id = "A", widthHint = 100.0, heightHint = 50.0)
            inner.nodes["B"] = GraphLayoutCompoundNode(id = "B", widthHint = 100.0, heightHint = 50.0)
            inner.edges["e1"] = GraphLayoutCompoundEdge("e1", "A", "B")
            root.children["K"] = inner
            root.edges["e2"] = edge("e2", "K", "e1")
            val r = layout(root, EdgeRouting.RECTILINEAR)
            val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
            val k = r.nodeLayoutsById.getValue("K")
            val eps = 1e-6
            assertTrue(
                e2.all { it.x >= k.globalX - eps && it.x <= k.globalX + k.width + eps && it.y >= k.globalY - eps && it.y <= k.globalY + k.height + eps },
                "$flowSide: e2 $e2 stays in K ${k.globalX},${k.globalY},${k.width},${k.height}"
            )
        }
    }

    @Test
    fun position_along_the_edge() {
        val root = abc(EdgeRouting.DIRECT)
        root.edges["e2"] = edge("e2", "C", "e1", targetAlong = 0.25)
        val r = layout(root, EdgeRouting.DIRECT)
        val e1 = assertNotNull(r.edgeRoutesByEdgeId["e1"])
        val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
        assertTrue(1.0 > distance(e2.last(), at(e1, 0.25)), "e2 ends a quarter along e1: $e2 (e1 $e1)")
    }

    @Test
    fun source_on_edge_and_both_ends_on_edges() {
        // {xor} between two associations: e3 from e1 to e2; also a note whose edge starts on e1.
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.DIRECT))
        listOf("A", "B", "C", "N").forEach { root.nodes[it] = node(it) }
        root.edges["e1"] = edge("e1", "A", "B")
        root.edges["e2"] = edge("e2", "A", "C")
        root.edges["x"] = edge("x", "e1", "e2")
        root.edges["n"] = edge("n", "e1", "N", sourceAlong = 0.5)
        listOf(EdgeRouting.DIRECT, EdgeRouting.RECTILINEAR).forEach { routing ->
            val r = layout(root, routing)
            val e1 = assertNotNull(r.edgeRoutesByEdgeId["e1"])
            val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
            val x = assertNotNull(r.edgeRoutesByEdgeId["x"], "$routing: x routed")
            assertTrue(1.0 > distance(x.first(), at(e1, 0.5)), "$routing: x starts on e1: $x")
            assertTrue(1.0 > distance(x.last(), at(e2, 0.5)), "$routing: x ends on e2: $x")
            val n = assertNotNull(r.edgeRoutesByEdgeId["n"])
            assertTrue(1.0 > distance(n.first(), at(e1, 0.5)), "$routing: n starts on e1: $n")
            assertTrue(onBorder(assertNotNull(r.nodeLayoutsById["N"]), n.last()), "$routing: n ends on N: $n")
        }
    }

    @Test
    fun chain_of_edges_on_edges() {
        val root = abc(EdgeRouting.DIRECT)
        root.nodes["D"] = node("D")
        root.edges["e3"] = edge("e3", "D", "e2")
        listOf(EdgeRouting.DIRECT, EdgeRouting.RECTILINEAR).forEach { routing ->
            val r = layout(root, routing)
            val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
            val e3 = assertNotNull(r.edgeRoutesByEdgeId["e3"], "$routing: e3 routed")
            assertTrue(1.0 > distance(e3.last(), at(e2, 0.5)), "$routing: e3 ends on e2: $e3 (e2 $e2)")
        }
    }

    @Test
    fun cycle_missing_and_bad_positions_are_reported() {
        val root = GraphLayoutCompoundGraph("root")
        listOf("A", "B").forEach { root.nodes[it] = node(it) }
        root.edges["e1"] = edge("e1", "e2", "A")
        root.edges["e2"] = edge("e2", "e1", "B")
        root.edges["e3"] = edge("e3", "A", "nothing")
        root.edges["e4"] = edge("e4", "e4", "A")
        root.edges["e5"] = edge("e5", "A", "e3", targetAlong = 1.5)
        val errors = state(root, EdgeRouting.DIRECT).validateInvariants().errors
        assertTrue(errors.any { "cycle" in it && "'e1'" in it && "'e2'" in it }, "cycle: $errors")
        assertTrue(errors.any { "'nothing' does not exist" in it }, "missing: $errors")
        assertTrue(errors.any { "'e4' source is the edge itself" in it }, "self: $errors")
        assertTrue(errors.any { "position 1.5" in it }, "position: $errors")
        assertFailsWith<IllegalArgumentException> { CompoundLayoutEngine().layout(state(root, EdgeRouting.DIRECT)) }
    }

    @Test
    fun id_of_both_a_node_and_an_edge_is_reported_when_an_end_names_it() {
        val root = GraphLayoutCompoundGraph("root")
        listOf("A", "B", "C").forEach { root.nodes[it] = node(it) }
        root.edges["C"] = edge("C", "A", "B")
        assertTrue(state(root, EdgeRouting.DIRECT).validateInvariants().isValid, "an edge may share an id no end names")
        root.edges["e2"] = edge("e2", "A", "C")
        val errors = state(root, EdgeRouting.DIRECT).validateInvariants().errors
        assertTrue(errors.any { "names both" in it }, "$errors")
    }

    @Test
    fun edge_hidden_in_a_collapsed_container_takes_the_note_to_the_container() {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.DIRECT))
        root.nodes["K"] = node("K")
        root.nodes["C"] = node("C")
        val inner = GraphLayoutCompoundGraph("K")
        listOf("A", "B").forEach { inner.nodes[it] = node(it) }
        inner.edges["e1"] = edge("e1", "A", "B")
        root.children["K"] = inner
        root.edges["e2"] = edge("e2", "C", "e1")
        inner.isCollapsed = true
        listOf(EdgeRouting.DIRECT, EdgeRouting.RECTILINEAR).forEach { routing ->
            val r = layout(root, routing)
            assertNull(r.edgeRoutesByEdgeId["e1"])
            val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"], "$routing: e2 routed")
            assertTrue(onBorder(assertNotNull(r.nodeLayoutsById["K"]), e2.last()), "$routing: e2 ends on K: $e2")
            assertEquals("C" to "K", r.edgeEndpointsByEdgeId["e2"])
        }
        inner.isCollapsed = false
        val r = layout(root, EdgeRouting.DIRECT)
        val e1 = assertNotNull(r.edgeRoutesByEdgeId["e1"])
        val e2 = assertNotNull(r.edgeRoutesByEdgeId["e2"])
        assertTrue(1.0 > distance(e2.last(), at(e1, 0.5)), "expanded: e2 ends on e1: $e2")
    }

    @Test
    fun note_is_placed_in_a_layer_between_the_ends_of_its_edge() {
        val r = layout(abc(EdgeRouting.DIRECT), EdgeRouting.DIRECT)
        val a = assertNotNull(r.nodeLayoutsById["A"])
        val b = assertNotNull(r.nodeLayoutsById["B"])
        val c = assertNotNull(r.nodeLayoutsById["C"])
        assertTrue(c.globalY >= a.globalY + a.height && c.globalY + c.height <= b.globalY, "C between A and B: $a $c $b")
    }

    @Test
    fun graph_without_edges_on_edges_is_unchanged() {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.DIRECT))
        listOf("A", "B", "C").forEach { root.nodes[it] = node(it) }
        root.edges["e1"] = edge("e1", "A", "B")
        val r = layout(root, EdgeRouting.DIRECT)
        assertTrue(r.edgeEndsOnEdgesByEdgeId.isEmpty())
        assertEquals(1, r.edgeRoutesByEdgeId.size)
    }

    @Test
    fun ends_follow_the_edges_as_drawn_in_dependency_order() {
        // e1 bends; as drawn, its start moved. e2 ends a quarter along e1, e3 ends halfway along e2.
        val drawnE1 = listOf(GraphPoint(16.0, 50.0), GraphPoint(80.0, 150.0), GraphPoint(80.0, 250.0))
        val routes = mutableMapOf(
            "e1" to drawnE1,
            "e2" to listOf(GraphPoint(200.0, 100.0), GraphPoint(40.0, 100.0)),
            "e3" to listOf(GraphPoint(300.0, 0.0), GraphPoint(120.0, 100.0))
        )
        val ends = mapOf(
            "e3" to EdgeEndsOnEdges(null, EdgeEndOnEdge("e2", 0.5, GraphPoint(120.0, 100.0))),
            "e2" to EdgeEndsOnEdges(null, EdgeEndOnEdge("e1", 0.25, GraphPoint(40.0, 100.0)))
        )
        val placed = placeEndsOnDrawnEdges(routes, ends)
        val e2End = routes.getValue("e2").last()
        assertTrue(1e-6 > distance(e2End, at(drawnE1, 0.25)), "e2 ends on drawn e1: $e2End")
        assertEquals(e2End, placed.getValue("e2").target?.point)
        val e3End = routes.getValue("e3").last()
        assertTrue(1e-6 > distance(e3End, at(routes.getValue("e2"), 0.5)), "e3 ends on e2 after e2 moved: $e3End")
    }

    @Test
    fun transition_uses_the_new_layouts_ends() {
        // e2 ended on e1 in the old layout and on node B in the new one: no end is moved onto e1.
        val root = abc(EdgeRouting.DIRECT)
        val from = layout(root, EdgeRouting.DIRECT)
        root.edges["e2"] = edge("e2", "C", "B")
        val to = layout(root, EdgeRouting.DIRECT)
        val drawn = interpolateLayouts(from, to, 0.5f, null).layout
        assertNull(drawn.edgeEndsOnEdgesByEdgeId["e2"])
    }
}
