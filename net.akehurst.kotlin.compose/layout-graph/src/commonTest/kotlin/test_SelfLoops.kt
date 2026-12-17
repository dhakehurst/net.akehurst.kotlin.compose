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

    @Test
    fun loop_keeps_clear_of_a_route_passing_beside_the_node() {
        // A at the origin; B above and C below, both a little right of A, so the edge from B to C runs straight down
        // past A's right side, closer than a loop there would reach.
        val router = OrthogonalEdgeRouter()
        val nodes = listOf(
            RouterNode("A", 0.0, 100.0, 100.0, 50.0, null),
            RouterNode("B", 80.0, 0.0, 60.0, 30.0, null),
            RouterNode("C", 80.0, 230.0, 60.0, 30.0, null)
        )
        val edges = listOf(RouterEdge("bc", "B", "C"), RouterEdge("aa", "A", "A"))
        val routes = router.route(nodes, edges)
        val bc = assertNotNull(routes["bc"])
        val aa = assertNotNull(routes["aa"])
        assertTrue(bc.all { 100.0 < it.x && 100.0 + 2 * router.margin > it.x }, "bc passes beside A, inside a loop's reach: $bc")
        segmentsOf(aa).forEach { s ->
            segmentsOf(bc).forEach { t -> assertFalse(crosses(s, t), "the loop crosses bc: $aa $bc") }
        }
    }

    @Test
    fun loop_side_counts_routes_not_their_pieces() {
        // Right of A one route zigzags through where a loop would go (five pieces); left of A two straight routes pass;
        // above and below A one straight route each. The loop takes the right: one route, the fewest, on the first side.
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 50.0)
        val far = OrthogonalEdgeRouter.Rect(1000.0, 1000.0, 1010.0, 1010.0)
        fun p(x: Double, y: Double) = GraphPoint(x, y)
        val routes = mapOf(
            "zigzag" to listOf(p(110.0, -100.0), p(110.0, 20.0), p(120.0, 20.0), p(120.0, 30.0), p(110.0, 30.0), p(110.0, 200.0)),
            "left1" to listOf(p(-10.0, -100.0), p(-10.0, 200.0)),
            "left2" to listOf(p(-15.0, -100.0), p(-15.0, 200.0)),
            "above" to listOf(p(-200.0, -10.0), p(300.0, -10.0)),
            "below" to listOf(p(-200.0, 60.0), p(300.0, 60.0))
        )
        val others = routes.keys.map { RouterEdge(it, "F", "F") }
        val loop = RouterEdge("aa", "A", "A")
        val placed = SelfLoopPlacer(12.0, 8.0).place(listOf(loop), others, routes, mapOf("A" to a, "F" to far), { n, o -> n == o })
        val route = assertNotNull(placed["aa"])
        assertTrue(route.all { 100.0 <= it.x }, "loop on A's right side: $route")
    }

    @Test
    fun nested_loops_keep_clear_of_a_route_running_beside_them() {
        // Nodes left of, above and below A leave only its right side for two loops. Another route runs down where the
        // second loop would go (two margins and one edge spacing out): spreading would push that loop onto the first
        // one, so it goes one edge spacing further out instead.
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 50.0)
        val rects = mapOf(
            "A" to a,
            "L" to OrthogonalEdgeRouter.Rect(-30.0, 0.0, -20.0, 50.0),
            "T" to OrthogonalEdgeRouter.Rect(0.0, -30.0, 100.0, -20.0),
            "B" to OrthogonalEdgeRouter.Rect(0.0, 70.0, 100.0, 80.0)
        )
        fun p(x: Double, y: Double) = GraphPoint(x, y)
        val routes = mapOf("pass" to listOf(p(132.0, -100.0), p(132.0, 200.0)))
        val loops = listOf(RouterEdge("aa", "A", "A"), RouterEdge("ab", "A", "A"))
        val placed = SelfLoopPlacer(12.0, 8.0).place(loops, listOf(RouterEdge("pass", "T", "B")), routes, rects, { n, o -> n == o })
        val middles = loops.map { e ->
            val r = assertNotNull(placed[e.id])
            assertEquals(r[1].x, r[2].x, "a loop on the right: $r")
            r[1].x
        }
        assertEquals(124.0, middles[0])
        assertTrue(middles.all { 8.0 <= abs(it - 132.0) }, "loops clear of the passing route: $middles")
        assertTrue(8.0 <= abs(middles[0] - middles[1]), "loops apart: $middles")
    }

    @Test
    fun loops_go_out_further_only_where_the_outermost_still_fits() {
        // As above, but R right of A leaves room for exactly two loops (2m + s + m/2 = 38 dp) and the route runs down
        // the first loop's line. Moving both loops out would put the second into R, so they keep their usual levels.
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 50.0)
        val rects = mapOf(
            "A" to a,
            "L" to OrthogonalEdgeRouter.Rect(-30.0, 0.0, -20.0, 50.0),
            "T" to OrthogonalEdgeRouter.Rect(0.0, -30.0, 100.0, -20.0),
            "B" to OrthogonalEdgeRouter.Rect(0.0, 70.0, 100.0, 80.0),
            "R" to OrthogonalEdgeRouter.Rect(138.5, 0.0, 150.0, 50.0)
        )
        fun p(x: Double, y: Double) = GraphPoint(x, y)
        val routes = mapOf("pass" to listOf(p(124.0, -100.0), p(124.0, 200.0)))
        val loops = listOf(RouterEdge("aa", "A", "A"), RouterEdge("ab", "A", "A"))
        val placed = SelfLoopPlacer(12.0, 8.0).place(loops, listOf(RouterEdge("pass", "T", "B")), routes, rects, { n, o -> n == o })
        val middles = loops.map { e -> assertNotNull(placed[e.id])[1].x }
        assertEquals(listOf(124.0, 132.0), middles, "loops at their usual levels, clear of R")
    }

    @Test
    fun loop_keeps_room_for_its_end_symbol_when_spread() {
        // An arrowhead 14 dp long at the loop's target end: like any edge, its last segment must keep that plus the gap.
        val router = OrthogonalEdgeRouter()
        val keepOuts = mutableMapOf<String, OrthogonalEdgeRouter.KeepOut>()
        val loop = RouterEdge("aa", "A", "A", targetEndLength = 14.0)
        router.selfLoopRoutes(listOf(RouterNode("A", 0.0, 0.0, 100.0, 50.0, null)), listOf(loop), emptyList(), emptyMap(), keepOutById = keepOuts)
        val keepOut = assertNotNull(keepOuts["aa"])
        assertEquals(0.0, keepOut.sourceEndLength)
        assertEquals(14.0 + router.endSymbolGap, keepOut.targetEndLength)
    }

    /** Container K holding only [inside], so it has just its padding around it, smaller than a loop's reach. */
    private fun containerWith(inside: GraphLayoutCompoundNode, loop: GraphLayoutCompoundEdge, routing: EdgeRouting): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = routing))
        root.nodes["K"] = node("K")
        val inner = GraphLayoutCompoundGraph(id = "K")
        inner.nodes[inside.id] = inside
        inner.edges[loop.id] = loop
        root.children["K"] = inner
        return root
    }

    private fun checkLoopInsideContainer(inside: GraphLayoutCompoundNode, loop: GraphLayoutCompoundEdge, routing: EdgeRouting) {
        val r = layout(containerWith(inside, loop, routing), routing)
        val k = r.nodeLayoutsById.getValue("K")
        val route = assertNotNull(r.edgeRoutesByEdgeId[loop.id])
        assertTrue(4 <= route.size, "a loop: $route")
        assertTrue(
            route.all { k.globalX <= it.x + 1e-6 && k.globalX + k.width >= it.x - 1e-6 && k.globalY <= it.y + 1e-6 && k.globalY + k.height >= it.y - 1e-6 },
            "the loop stays inside its container ${k.globalX}, ${k.globalY}, ${k.width} x ${k.height}: $route"
        )
    }

    @Test
    fun rectilinear_loop_stays_inside_its_container() = checkLoopInsideContainer(node("A"), GraphLayoutCompoundEdge("aa", "A", "A"), EdgeRouting.RECTILINEAR)

    @Test
    fun direct_loop_stays_inside_its_container() = checkLoopInsideContainer(node("A"), GraphLayoutCompoundEdge("aa", "A", "A"), EdgeRouting.DIRECT)

    @Test
    fun loop_on_a_port_stays_inside_the_container_of_the_ports_owner() {
        val a = GraphLayoutCompoundNode(
            id = "A", widthHint = 100.0, heightHint = 50.0,
            ports = listOf(GraphLayoutCompoundPort("P", BorderSide.RIGHT, widthHint = 10.0, heightHint = 10.0))
        )
        checkLoopInsideContainer(a, GraphLayoutCompoundEdge("pp", "P", "P"), EdgeRouting.RECTILINEAR)
    }

    @Test
    fun loop_takes_a_side_that_stays_inside_the_container() {
        // A has 12 dp of its container K on the right, left and top, and 100 dp below: the loop goes below.
        val a = OrthogonalEdgeRouter.Rect(12.0, 12.0, 112.0, 62.0)
        val k = OrthogonalEdgeRouter.Rect(0.0, 0.0, 124.0, 162.0)
        val placed = SelfLoopPlacer(12.0, 8.0).place(
            listOf(RouterEdge("aa", "A", "A")), emptyList(), emptyMap(), mapOf("A" to a, "K" to k), { _, _ -> true },
            holders = { listOf(k) }
        )
        val route = assertNotNull(placed["aa"])
        assertTrue(route.all { 62.0 <= it.y }, "loop below A: $route")
    }

    @Test
    fun a_loop_whose_ends_were_spread_onto_each_other_is_no_loop() {
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 50.0)
        val placer = SelfLoopPlacer(12.0, 8.0)
        fun p(x: Double, y: Double) = GraphPoint(x, y)
        assertTrue(placer.isLoopOn(listOf(p(100.0, 15.0), p(124.0, 15.0), p(124.0, 35.0), p(100.0, 35.0)), a))
        assertFalse(placer.isLoopOn(listOf(p(100.0, 25.0), p(124.0, 25.0), p(124.0, 25.0), p(100.0, 25.0)), a), "ends on each other")
        assertFalse(placer.isLoopOn(listOf(p(100.0, 15.0), p(124.0, 15.0), p(124.0, 60.0), p(90.0, 60.0), p(90.0, 50.0)), a), "back in through another side")
    }

    private fun checkPortToOwner(routing: EdgeRouting, fromPort: Boolean, ownerIsContainer: Boolean) {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = routing))
        root.nodes["A"] = GraphLayoutCompoundNode(
            id = "A", widthHint = 100.0, heightHint = 60.0,
            ports = listOf(GraphLayoutCompoundPort("P", BorderSide.RIGHT, widthHint = 10.0, heightHint = 10.0))
        )
        if (ownerIsContainer) {
            val inner = GraphLayoutCompoundGraph(id = "A")
            inner.nodes["X"] = node("X")
            root.children["A"] = inner
        }
        root.edges["pa"] = if (fromPort) GraphLayoutCompoundEdge("pa", "P", "A") else GraphLayoutCompoundEdge("pa", "A", "P")
        val r = layout(root, routing)
        val a = r.nodeLayoutsById.getValue("A")
        val p = r.nodeLayoutsById.getValue("P")
        val found = assertNotNull(r.edgeRoutesByEdgeId["pa"])
        val route = if (fromPort) found else found.reversed()
        val what = "$routing fromPort=$fromPort container=$ownerIsContainer: $found, A ${a.globalX},${a.globalY},${a.width},${a.height}"
        val right = a.globalX + a.width
        assertTrue(4 <= route.size, "a loop: $what")
        // Out of the port along its side's normal (to the right) ...
        assertTrue(1e-6 > abs(route[0].y - route[1].y) && route[1].x > route[0].x, "leaves P to the right: $what")
        assertTrue(route[0].y >= p.globalY && route[0].y <= p.globalY + p.height, "starts at P: $what")
        // ... and back into A through its right side, beside the port.
        val last = route.last()
        val beforeLast = route[route.size - 2]
        assertTrue(1e-6 > abs(last.x - right) && 1e-6 > abs(beforeLast.y - last.y) && beforeLast.x > last.x, "enters A from the right: $what")
        assertTrue(last.y < p.globalY || last.y > p.globalY + p.height, "beside P: $what")
        assertTrue(route.all { it.x >= right - 1e-6 }, "outside A: $what")
    }

    @Test
    fun edge_from_a_port_to_its_owner_is_drawn_like_a_self_loop() {
        listOf(EdgeRouting.RECTILINEAR, EdgeRouting.BUS, EdgeRouting.DIRECT).forEach { routing ->
            listOf(true, false).forEach { fromPort ->
                listOf(false, true).forEach { container -> checkPortToOwner(routing, fromPort, container) }
            }
        }
    }

    @Test
    fun port_loop_on_a_side_shorter_than_the_margin_stays_on_that_side() {
        // A's right side is 8 dp long, less than the router margin: the loop comes back at the side's middle.
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 8.0)
        val p = OrthogonalEdgeRouter.Rect(95.0, 1.0, 105.0, 7.0)
        val route = PortLoopPlacer(12.0, 8.0).portLoop(p, a, BorderSide.RIGHT, 0)
        assertEquals(4, route.size, "$route")
        assertEquals(GraphPoint(100.0, 4.0), route.last(), "$route")
    }

    @Test
    fun port_loop_of_a_port_inside_its_owner_goes_out_of_the_owner() {
        // P is placed inside A, 20 dp in from A's right side: the loop still turns outside A.
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 60.0)
        val p = OrthogonalEdgeRouter.Rect(70.0, 10.0, 80.0, 20.0)
        val route = PortLoopPlacer(12.0, 8.0).portLoop(p, a, BorderSide.RIGHT, 0)
        assertEquals(GraphPoint(80.0, 15.0), route.first(), "$route")
        assertTrue(100.0 < route[1].x && 100.0 < route[2].x, "corners outside A: $route")
        assertEquals(100.0, route.last().x, "$route")
    }

    @Test
    fun port_loop_comes_back_clear_of_a_neighbouring_port() {
        // P1 and P2 on A's right side: the way towards the middle is blocked by P2, so the loop comes back the other way.
        val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 60.0)
        val p1 = OrthogonalEdgeRouter.Rect(95.0, 24.0, 105.0, 34.0)
        val p2 = OrthogonalEdgeRouter.Rect(95.0, 42.0, 105.0, 52.0)
        val route = PortLoopPlacer(12.0, 8.0).portLoop(p1, a, BorderSide.RIGHT, 0, listOf(p2))
        assertEquals(4, route.size, "$route")
        val back = route.last()
        assertEquals(100.0, back.x, "$route")
        assertTrue(back.y <= p1.top - 6.0 || p1.bottom + 6.0 <= back.y, "comes back clear of P1: $route")
        assertTrue(back.y <= p2.top - 6.0 || p2.bottom + 6.0 <= back.y, "comes back clear of P2: $route")
    }

    @Test
    fun port_loops_keep_clear_of_neighbouring_ports_and_their_edges() {
        listOf(2, 3, 4).forEach { portCount ->
            val router = OrthogonalEdgeRouter()
            val half = router.margin / 2.0
            val ports = (1..portCount).map { i ->
                RouterNode("P$i", 95.0, 60.0 * i / (portCount + 1) - 5.0, 10.0, 10.0, null, borderHostId = "A", borderSide = BorderSide.RIGHT)
            }
            val nodes = listOf(RouterNode("A", 0.0, 0.0, 100.0, 60.0, null), RouterNode("B", 200.0, 10.0, 40.0, 40.0, null)) + ports
            val edges = listOf(RouterEdge("pa", "P1", "A", targetEndWidth = 10.0), RouterEdge("pa2", "P1", "A", targetEndWidth = 10.0)) +
                (2..portCount).map { RouterEdge("qb$it", "P$it", "B", targetEndWidth = 10.0) }
            val routes = router.route(nodes, edges)
            val a = OrthogonalEdgeRouter.Rect(0.0, 0.0, 100.0, 60.0)
            listOf("pa", "pa2").forEach { id ->
                val route = routes.getValue(id)
                assertEquals(4, route.size, "$portCount ports, $id: $route")
                assertEquals(a.right, route.last().x, "$portCount ports, $id: $route")
                // With two ports there is room to keep half the margin from P2; with more, the side is full, so the
                // loop comes back between two ports.
                val clearance = if (2 == portCount) half else 0.0
                ports.drop(1).forEach { p ->
                    val near = OrthogonalEdgeRouter.Rect(p.x, p.y, p.x + p.width, p.y + p.height).inflate(clearance - 1e-6)
                    assertTrue(route.zipWithNext().none { (u, v) -> near.crossedBy(u, v, 1e-6) }, "$portCount ports, $id runs by ${p.id}: $route")
                }
            }
            // No two lines run on top of each other, except where two edges leave the same port point (as any two do).
            val segs = routes.flatMap { (id, pts) -> pts.zipWithNext().mapIndexed { k, seg -> Triple(id, k, seg) } }
            segs.forEach { (i, k, s) ->
                segs.filter { (j, l, t) -> i < j && !(0 == k && 0 == l && s.first == t.first) }.forEach { (j, _, t) ->
                    assertFalse(overlap(s, t), "$portCount ports: $i and $j overlap: ${routes[i]} ${routes[j]}")
                }
            }
        }
    }

    @Test
    fun a_self_loop_on_a_port_goes_out_of_the_port_s_outward_side() {
        // P is on A's left side and counts as inside A, so A is no obstacle to P's loop; still the loop may only leave
        // P outwards, to the left (formal spec part 1, H12), not on P's other sides.
        listOf(BorderSide.LEFT, BorderSide.TOP).forEach { side ->
            val p = when (side) {
                BorderSide.LEFT -> RouterNode("P", -5.0, 25.0, 10.0, 10.0, "A", borderHostId = "A", borderSide = side)
                else -> RouterNode("P", 45.0, -5.0, 10.0, 10.0, "A", borderHostId = "A", borderSide = side)
            }
            val nodes = listOf(RouterNode("A", 0.0, 0.0, 100.0, 60.0, null), p)
            val route = OrthogonalEdgeRouter().route(nodes, listOf(RouterEdge("pp", "P", "P"))).getValue("pp")
            assertEquals(4, route.size, "$side: $route")
            when (side) {
                BorderSide.LEFT -> assertTrue(route.all { p.x + 1e-6 >= it.x } && route[1].x < p.x - 1e-6, "$side: $route")
                else -> assertTrue(route.all { p.y + 1e-6 >= it.y } && route[1].y < p.y - 1e-6, "$side: $route")
            }
        }
    }

    @Test
    fun loops_of_one_node_do_not_share_a_line() {
        // A has a self loop on its right side, its middle at x = 129 from y = 25 to 35, and ports P1 and P2 on that
        // side, each with an edge back into A. The port loops go out at least as far as the self loop would, so
        // without spacing their middles would lie on the self loop's line or on each other's.
        val a = RouterNode("A", 0.0, 0.0, 100.0, 60.0, null)
        // P1 sits wholly outside A, further out than the margin.
        val p1 = RouterNode("P1", 100.0, 10.0, 18.0, 10.0, null, borderHostId = "A", borderSide = BorderSide.RIGHT)
        val p2 = RouterNode("P2", 95.0, 40.0, 10.0, 10.0, null, borderHostId = "A", borderSide = BorderSide.RIGHT)
        val nodes = listOf(a, p1, p2)
        val rects = nodes.associate { it.id to OrthogonalEdgeRouter.Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        val selfLoop = listOf(GraphPoint(100.0, 25.0), GraphPoint(129.0, 25.0), GraphPoint(129.0, 35.0), GraphPoint(100.0, 35.0))
        val edges = listOf(RouterEdge("p1a", "P1", "A"), RouterEdge("p2a", "P2", "A"))
        val placed = PortLoopPlacer(12.0, 8.0).loops(edges, nodes.associateBy { it.id }, rects, mapOf("aa" to selfLoop))
        val middles = (placed.values + listOf(selfLoop)).map { it[1] to it[2] }
        middles.forEachIndexed { i, m ->
            middles.drop(i + 1).forEach { n ->
                val top = maxOf(minOf(m.first.y, m.second.y), minOf(n.first.y, n.second.y))
                val bottom = minOf(maxOf(m.first.y, m.second.y), maxOf(n.first.y, n.second.y))
                val overlap = bottom - top
                assertTrue(0.0 >= overlap || 8.0 - 1e-6 <= abs(m.first.x - n.first.x), "middles $m and $n share a line: $placed")
            }
        }
    }

    /** Whether segments [s] and [t] lie on the same line and overlap. */
    private fun overlap(s: Pair<GraphPoint, GraphPoint>, t: Pair<GraphPoint, GraphPoint>): Boolean {
        fun range(a: Double, b: Double) = minOf(a, b)..maxOf(a, b)
        val sH = 1e-6 > abs(s.first.y - s.second.y)
        val tH = 1e-6 > abs(t.first.y - t.second.y)
        return when {
            sH && tH && 1e-6 > abs(s.first.y - t.first.y) -> lengthOf(range(s.first.x, s.second.x), range(t.first.x, t.second.x))
            !sH && !tH && 1e-6 > abs(s.first.x - t.first.x) -> lengthOf(range(s.first.y, s.second.y), range(t.first.y, t.second.y))
            else -> false
        }
    }

    private fun lengthOf(u: ClosedFloatingPointRange<Double>, v: ClosedFloatingPointRange<Double>) =
        1e-6 < minOf(u.endInclusive, v.endInclusive) - maxOf(u.start, v.start)

    /** Whether segments [s] and [t] (one horizontal, one vertical) cross. */
    private fun crosses(s: Pair<GraphPoint, GraphPoint>, t: Pair<GraphPoint, GraphPoint>): Boolean {
        val (h, v) = if (1e-6 > abs(s.first.y - s.second.y)) s to t else t to s
        val hx = minOf(h.first.x, h.second.x)..maxOf(h.first.x, h.second.x)
        val vy = minOf(v.first.y, v.second.y)..maxOf(v.first.y, v.second.y)
        return v.first.x in hx && h.first.y in vy
    }
}
