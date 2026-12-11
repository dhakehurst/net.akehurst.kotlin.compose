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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class test_SelfLoops {

    private fun node(id: String) = GraphLayoutCompoundNode(id = id, widthHint = 100.0, heightHint = 50.0)

    private fun layout(root: GraphLayoutCompoundGraph, routing: EdgeRouting) =
        CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root))

    private fun aWithLoop(routing: EdgeRouting): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = routing))
        root.nodes["A"] = node("A")
        root.nodes["B"] = node("B")
        root.edges["ab"] = GraphLayoutCompoundEdge("ab", "A", "B")
        root.edges["aa"] = GraphLayoutCompoundEdge("aa", "A", "A")
        return root
    }

    private fun checkLoop(routing: EdgeRouting) {
        val r = layout(aWithLoop(routing), routing)
        val a = assertNotNull(r.nodeLayoutsById["A"])
        val route = assertNotNull(r.edgeRoutesByEdgeId["aa"], "the self loop has a route")
        assertTrue(4 <= route.size, "a loop: $route")
        assertTrue(onBorderOf(a, route.first()), "starts on A's border: $route")
        assertTrue(onBorderOf(a, route.last()), "ends on A's border: $route")
        assertTrue(route.drop(1).dropLast(1).none { onBorderOf(a, it) }, "goes out of A: $route")
        assertFalse(crossesNode(route, a), "does not cross A: $route")
        assertEquals("A" to "A", r.edgeEndpointsByEdgeId["aa"])
        // A's other edge leaves its bottom; the loop takes a free side, the right.
        assertTrue(route.all { it.x >= a.globalX + a.width - 1e-6 }, "loop on A's right side: $route")
    }

    @Test
    fun rectilinear_self_loop_is_a_small_loop_on_a_side() = checkLoop(EdgeRouting.RECTILINEAR)

    @Test
    fun direct_self_loop_is_a_small_loop_on_a_side() = checkLoop(EdgeRouting.DIRECT)

    @Test
    fun bus_self_loop_is_a_small_loop_on_a_side() = checkLoop(EdgeRouting.BUS)

    @Test
    fun loop_keeps_clear_of_a_node_beside_it() {
        // B is just right of A, too close for a loop there; the loop goes to the left side.
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(nodeSpacing = 10.0))
        root.nodes["A"] = node("A")
        root.nodes["B"] = node("B")
        root.nodes["C"] = node("C")
        root.edges["ca"] = GraphLayoutCompoundEdge("ca", "C", "A")
        root.edges["cb"] = GraphLayoutCompoundEdge("cb", "C", "B")
        root.edges["aa"] = GraphLayoutCompoundEdge("aa", "A", "A")
        val r = layout(root, EdgeRouting.RECTILINEAR)
        val a = r.nodeLayoutsById.getValue("A")
        val route = assertNotNull(r.edgeRoutesByEdgeId["aa"])
        r.nodeLayoutsById.values.filter { "A" != it.nodeId }.forEach { n ->
            assertFalse(crossesNode(route, n), "loop crosses ${n.nodeId}: $route")
        }
        assertTrue(onBorderOf(a, route.first()) && onBorderOf(a, route.last()), "$route")
    }

    @Test
    fun two_loops_on_a_node_nest() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["A"] = node("A")
        root.edges["l1"] = GraphLayoutCompoundEdge("l1", "A", "A")
        root.edges["l2"] = GraphLayoutCompoundEdge("l2", "A", "A")
        val r = layout(root, EdgeRouting.RECTILINEAR)
        val l1 = r.edgeRoutesByEdgeId.getValue("l1")
        val l2 = r.edgeRoutesByEdgeId.getValue("l2")
        assertFalse(shareSegment(l1, l2), "loops overlap: $l1 $l2")
        assertTrue(l2.maxOf { it.x } > l1.maxOf { it.x }, "second loop outside the first: $l1 $l2")
    }

    @Test
    fun self_loop_of_a_node_in_a_collapsed_container_is_hidden() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["K"] = node("K")
        val inner = GraphLayoutCompoundGraph(id = "K", isCollapsed = true)
        inner.nodes["A"] = node("A")
        inner.edges["aa"] = GraphLayoutCompoundEdge("aa", "A", "A")
        root.children["K"] = inner
        val r = layout(root, EdgeRouting.RECTILINEAR)
        assertNull(r.edgeRoutesByEdgeId["aa"], "a loop inside a collapsed container is hidden with it")
    }
}
